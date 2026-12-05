package dev.luma.keyboard.translation

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import dev.luma.keyboard.engine.*
import dev.luma.keyboard.ime.AndroidEditorPort
import dev.luma.keyboard.settings.KeyboardPreferences
import dev.luma.keyboard.ui.IosKeyboardView
import kotlinx.coroutines.*

/** Separate editor and session: source text never touches the application's InputConnection. */
class KeyboardTranslator(
    context: Context,private val scope: CoroutineScope,private val keyboard: IosKeyboardView,
    private val currentField: ()->Long,private val decodePinyin: suspend (String)->List<String>,private val insert: (String)->Boolean,private val closePanel: ()->Unit,
    private val engine: TranslationEngine=LocalTranslationEngine()
) {
    val view=TranslationPanel(context)
    val draft=TranslationDraft()
    private val settings=TranslationSettings(context)
    private val info=EditorInfo()
    private val connection=view.editor.onCreateInputConnection(info)
    private val port=AndroidEditorPort({connection},{info},{code->connection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,code));connection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP,code))},{c->connection?.commitText(c.toString(),1)})
    private val session=InputSession(port)
    private var preferences=KeyboardPreferences()
    private var active=false
    private enum class ModelState { CHECKING, MISSING, DOWNLOADING, READY }
    private var models=ModelState.CHECKING
    private var job: Job?=null
    private var modelsJob: Job?=null
    private var raw=""
    private var choices=emptyList<String>()
    private var conversion=0L
    private var conversionJob: Job?=null
    private var lastShift=0L
    init {
        view.onClose=closePanel;view.onSource={setPair(it,draft.target)};view.onTarget={setPair(draft.source,it)}
        view.onSwap={setPair(draft.target,draft.source,draft.result.takeIf(String::isNotBlank))}
        view.onText={if(active && !view.mutating)changed()}
        view.onSelection={if(active){session.selectionChanged();raw="";conversion++;conversionJob?.cancel();keyboard.setCandidates(emptyList());update()}}
        view.onTranslate={
            when(models) {
                ModelState.MISSING -> view.confirmDownload(::download)
                ModelState.READY -> translate(false)
                else -> Unit
            }
        }
        view.onInsert=::insertResult
        view.onClear={mutate {session.reset(EditorPolicy(1));view.editor.text?.clear()};raw="";conversion++;conversionJob?.cancel();choices=emptyList();keyboard.setCandidates(emptyList());update()}
        view.onCancel={
            if(models==ModelState.DOWNLOADING) {
                cancelPending();models=ModelState.MISSING
                view.status(TranslationStatus.NEEDS_MODEL,"Đã hủy chờ. Gói dịch có thể vẫn đang tải.")
            }
        }
    }
    fun open(prefs: KeyboardPreferences,field: Long) {
        preferences=prefs;active=true;draft.open(field,"vi","en")
        info.imeOptions=EditorInfo.IME_FLAG_NO_ENTER_ACTION
        session.reset(EditorPolicy(1));session.autoCap=prefs.autoCap;session.composeWords=true
        session.doubleSpace=prefs.doubleSpace;session.language=prefs.language
        session.refreshCaps()
        val keyboardSource=prefs.language.tag.substringBefore('-').takeIf(TranslationLanguages::known) ?: "en"
        val source=settings.source?.takeIf(TranslationLanguages::known) ?: keyboardSource
        val target=settings.target?.takeIf(TranslationLanguages::known) ?: if(source=="vi")"en" else "vi"
        setPair(source,target,remember=false)
        view.editor.requestFocus();keyboard.translationMode=true;keyboard.resetTouchState();update()
    }
    fun updatePreferences(prefs: KeyboardPreferences) {preferences=prefs;update();view.palette(prefs.theme.isDark(view.resources.configuration.uiMode))}
    private fun mutate(action: ()->Unit) {
        val nested=view.mutating
        view.mutating=true
        try {port.batchEdit(action)} finally {
            view.mutating=nested
            if(!nested && active && view.editor.text.toString()!=draft.text)changed()
        }
    }
    private fun setPair(source: String,target: String,replacement: String?=null,remember: Boolean=true) {
        if(!TranslationLanguages.known(source) || !TranslationLanguages.known(target))return
        cancelPending();models=ModelState.CHECKING
        draft.languages(source,target);view.languages(source,target);view.result("")
        if(remember)settings.remember(source,target)
        view.recentSources=settings.recent(true);view.recentTargets=settings.recent(false)
        mutate {
            session.finish()
            if(replacement!=null) {
                view.editor.setText(replacement)
                view.editor.setSelection(view.editor.length())
            }
        }
        raw="";conversion++;conversionJob?.cancel();choices=emptyList();keyboard.setCandidates(emptyList())
        session.language=preferences.language.takeIf {it.tag.substringBefore('-')==source}
            ?: InputLanguage.entries.firstOrNull {it.tag.substringBefore('-')==source} ?: InputLanguage.ENGLISH
        session.refreshCaps()
        update();checkModels()
    }
    private fun valid(token: Long)=active && draft.field==currentField() && draft.version==token
    private fun checkModels() {
        view.status(TranslationStatus.CHECKING,"Đang kiểm tra gói dịch…")
        modelsJob=scope.launch {
            try {
                val (found,downloaded)=withTimeout(15000) {
                    engine.ready(draft.source,draft.target) to engine.downloaded()
                }
                if(!active || draft.field!=currentField())return@launch
                view.offlineLanguages=downloaded
                if(found){models=ModelState.READY;translate(true)}
                else needsModel("Tải gói một lần để dịch ngoại tuyến.")
            }catch(_: TimeoutCancellationException){needsModel("Kiểm tra quá lâu. Chạm Tải gói để thử lại.")}
            catch(e: CancellationException){throw e}
            catch(_: Exception){needsModel("Chưa kiểm tra được gói dịch.")}
        }
    }
    private fun needsModel(message: String) {
        if(!active || draft.field!=currentField())return
        models=ModelState.MISSING
        view.status(TranslationStatus.NEEDS_MODEL,message)
    }
    private fun cancelPending() {job?.cancel();modelsJob?.cancel();job=null;modelsJob=null}
    private fun download(wifiOnly: Boolean) {
        if(!active || currentField()!=draft.field || models!=ModelState.MISSING)return
        cancelPending();models=ModelState.DOWNLOADING
        val source=draft.source;val target=draft.target;val field=draft.field
        view.status(TranslationStatus.DOWNLOADING,"Đang tải gói dịch…")
        modelsJob=scope.launch {
            try {
                withTimeout(600000){engine.download(source,target,wifiOnly)}
                if(!active || field!=currentField() || draft.source!=source || draft.target!=target)return@launch
                view.offlineLanguages+=setOf(source,target);models=ModelState.READY;translate(false)
            }catch(_: TimeoutCancellationException){needsModel("Tải quá lâu. Bạn có thể thử lại.")}
            catch(e: CancellationException){throw e}
            catch(_: Exception){needsModel("Tải chưa thành công. Kiểm tra mạng và dung lượng.")}
        }
    }
    private fun changed() {
        val text=view.editor.text?.toString().orEmpty()
        if(text==draft.text)return
        draft.edit(text)
        if(models==ModelState.READY)translate(true)
    }
    private fun translate(debounce: Boolean) {
        if(models!=ModelState.READY || !active || draft.field!=currentField())return
        job?.cancel();draft.invalidateResult();view.result("")
        if(draft.text.isBlank()) {view.status(TranslationStatus.READY);return}
        view.status(TranslationStatus.TRANSLATING,"Đang dịch…")
        val token=draft.version;val field=draft.field;val source=draft.source;val target=draft.target;val text=draft.text
        job=scope.launch {
            if(debounce)delay(280)
            if(!valid(token))return@launch
            try {
                val result=withTimeout(30000){engine.translate(source,target,text)}
                if(!valid(token))return@launch
                if(result.isBlank()) {view.status(TranslationStatus.RETRY,"Chưa có bản dịch.");return@launch}
                if(draft.accept(token,field,result)){view.status(TranslationStatus.READY);view.result(result)}
            }catch(_: TimeoutCancellationException){if(valid(token))view.status(TranslationStatus.RETRY,"Dịch quá lâu.")}
            catch(e: CancellationException){throw e}
            catch(_: Exception){if(valid(token))view.status(TranslationStatus.RETRY,"Chưa dịch được câu này.")}
        }
    }
    private fun insertResult() {
        if(!active || currentField()!=draft.field || draft.result.isBlank() || view.editor.text.toString()!=draft.text)return
        if(!insert(draft.result)) {
            Toast.makeText(view.context,"Chưa chèn được. Hãy thử lại trong ô nhập hiện tại.",Toast.LENGTH_SHORT).show()
            return
        }
        mutate {session.reset(EditorPolicy(1));view.editor.text?.clear()}
        raw="";conversion++;conversionJob?.cancel();choices=emptyList();keyboard.setCandidates(emptyList());update()
    }
    fun handle(key: String) {
        if(!active || draft.field!=currentField())return
        mutate {
            if(key=="CLOSE_TRANSLATION" || key=="TRANSLATE"){closePanel();return@mutate}
            if(key=="RETURN"){if(draft.result.isNotBlank())insertResult()else view.onTranslate();return@mutate}
            if(key=="LANG") {session.language=EnabledLanguages.next(session.language,preferences.enabledLanguages);raw="";conversion++;choices=emptyList();keyboard.setCandidates(emptyList());update();return@mutate}
            if(key.startsWith("CANDIDATE:")) {
                val parts=key.split(':',limit=3);val word=choices.getOrNull(parts.getOrNull(1)?.toIntOrNull() ?: -1) ?: return@mutate
                if(parts.getOrNull(2)==word){session.offerWord(word);session.finish();raw="";conversion++;choices=emptyList();keyboard.setCandidates(emptyList());update()};return@mutate
            }
            if((session.language.kana || session.language==InputLanguage.CHINESE_PINYIN) && convert(key)) {update();return@mutate}
            when {
                key=="SHIFT"->{val now=SystemClock.uptimeMillis();session.shift(preferences.options.capsLock && now-lastShift in 1..300);lastShift=now}
                key=="DELETE"->session.delete()
                key=="SPACE"->session.type(" ",SystemClock.uptimeMillis())
                key=="FINISH" || key=="CURSOR_START"->session.finish()
                key.startsWith("CURSOR:")->repeat(kotlin.math.abs(key.substringAfter(':').toIntOrNull() ?: 0)){session.move(if(key.substringAfter(':').startsWith('-'))-1 else 1)}
                key.startsWith("LITERAL:")->session.insertLiteral(key.substringAfter(':'))
                key.startsWith("EMOJI:")->session.insertEmoji(key.substringAfter(':'))
                key.length==1->session.type(key)
            }
        }
        update()
    }
    private fun convert(key: String): Boolean {
        if(key.length==1 && (key[0].isLetter() || key=="'")){raw=(raw+key.lowercase()).take(39);refreshConversion();return true}
        if(key=="DELETE" && raw.isNotEmpty()){raw=raw.dropLast(1);refreshConversion();return true}
        if(key=="SPACE" && raw.isNotEmpty()){session.offerWord(choices.firstOrNull() ?: session.compositionText);session.finish();raw="";conversion++;choices=emptyList();keyboard.setCandidates(emptyList());return true}
        if(key!="SHIFT" && raw.isNotEmpty()){session.finish();raw="";conversion++;choices=emptyList();keyboard.setCandidates(emptyList())}
        return false
    }
    private fun refreshConversion() {
        val text=raw;val token=++conversion
        if(session.language.kana){session.offerWord(KanaComposer.render(raw,session.language==InputLanguage.JAPANESE_KATAKANA));choices=listOf(KanaComposer.render(raw,false,true),KanaComposer.render(raw,true,true)).distinct();keyboard.setCandidates(choices);return}
        session.offerWord(raw);choices=emptyList();keyboard.setCandidates(emptyList())
        conversionJob?.cancel();if(raw.isEmpty())return
        conversionJob=scope.launch {
            val result=decodePinyin(text)
            if(active && token==conversion && text==raw){choices=result;keyboard.setCandidates(choices)}
        }
    }
    fun glide(stroke: List<StrokePoint>,decode: suspend (InputLanguage,List<StrokePoint>)->List<String>) {
        if(!active || !preferences.glide || session.language.glideTag==null)return
        val token=++conversion;val language=session.language;val uppercase=session.shifted
        conversionJob?.cancel()
        conversionJob=scope.launch {
            val words=decode(language,stroke)
            if(!active || currentField()!=draft.field || token!=conversion || words.isEmpty())return@launch
            mutate {
                session.finish()
                if(view.editor.selectionStart>0 && view.editor.text?.getOrNull(view.editor.selectionStart-1)?.isWhitespace()==false)session.insertLiteral(" ")
                choices=words.map {if(uppercase)it.replaceFirstChar(Char::titlecase)else it};session.offerWord(choices.first());keyboard.setCandidates(choices)
            }
            update()
        }
    }
    private fun update(){if(active)keyboard.updateState(preferences.copy(language=session.language,options=preferences.options.copy(voiceEnabled=false,clipboardEnabled=false)),EditorPolicy(1),session.shifted,session.capsLock)}
    fun relayout(){view.applyOrientation();keyboard.requestLayout()}
    fun close(){active=false;draft.close();cancelPending();conversion++;conversionJob?.cancel();mutate {session.finish();view.clear()};engine.close()}
}
