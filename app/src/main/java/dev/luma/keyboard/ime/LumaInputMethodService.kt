package dev.luma.keyboard.ime

import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.*
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast
import dev.luma.keyboard.emoji.EmojiRepository
import dev.luma.keyboard.engine.*
import dev.luma.keyboard.ibbkey.IBBKeyFeatures
import dev.luma.keyboard.ibbkey.EmailCompletions
import dev.luma.keyboard.settings.*
import dev.luma.keyboard.ui.IosKeyboardView
import dev.luma.keyboard.ui.ImeInsetFrame
import dev.luma.keyboard.ui.HandwritingPanel
import dev.luma.keyboard.ui.ClipboardPanel
import dev.luma.keyboard.clipboard.*
import dev.luma.keyboard.voice.VoiceController
import androidx.core.view.inputmethod.*
import kotlinx.coroutines.*
import dev.luma.keyboard.diagnostics.ImePerformance
import java.util.Locale
import java.util.concurrent.Executors

class LumaInputMethodService : InputMethodService() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private lateinit var store: SettingsStore
    private var preferences=IBBKeyFeatures.keyboardPreferences(KeyboardPreferences())
    private var keyboard: IosKeyboardView? = null
    private var inkPanel: HandwritingPanel?=null
    private var rootView: FrameLayout?=null
    private var handwriting: HandwritingRecognizer?=null
    private var inkShowing=false
    private var inkReady=false
    private var inkCandidates=emptyList<String>()
    private var inkRequest=0L
    private var inkJob: Job?=null
    private val worker=Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var pinyin: PinyinDecoder?=null
    private var pinyinCandidates=emptyList<PinyinCandidate>()
    private val conversionRaw=StringBuilder()
    private var candidates=emptyList<String>()
    private var candidateKind=""
    private var generation=0L
    private var conversionRequest=0L
    private var selectingPinyin=false
    private val queuedKeys=ArrayDeque<String>()
    private var glideDecoder: GlideDecoder?=null
    private var glideLanguage: InputLanguage?=null
    @Volatile private var nextKeyModel: NextKeyModel?=null
    @Volatile private var nextKeyTag: String?=null
    private var touchPriorCache: Pair<String,Map<Char,Double>>?=null
    private var touchJob: Job?=null
    private var wordAdvisor: WordSuggestions?=null
    private var contextualAdvisor: ContextSuggestions?=null
    private lateinit var learningStore: LearningStore
    private var learning=LearningState()
    private val learningContext=LearningContext()
    private val learningEvents=kotlinx.coroutines.channels.Channel<LearningEvent>(128)
    private var learningCursor=-1
    private var selectionStart=-1
    private var selectionEnd=-1
    private var trackpad: TrackpadCursor?=null
    private var trackpadFallback=false
    private var wordsTag: String?=null
    private var lexicon=emptyList<LexiconWord>()
    private var appliedDark: Boolean?=null
    private var appliedSurface: Int?=null
    private var personalWords=emptyList<PersonalWord>()
    private var adviceRaw=""
    private var advice=WordAdvice(emptyList())
    private var adviceJob: Job?=null
    private var flickWords=emptyList<FlickWord>()
    private var flickRaw=""
    private var flickContext: List<String>?=null
    private var flickCycle: FlickCycle?=null
    private data class FlickCycle(
        val key: Char,val variants: List<String>,val current: Int,val anchor: String
    ) {
        val written get()=variants[current]+" "
        val next get()=(current+1)%variants.size
        val suggestion get()=FlickWord(key,variants[next],variants.filterIndexed {index,_->index!=next})
    }
    private var selectionCollapsed=true
    private var hasSelection=false
    private var clipboardHasContent=false
    private var canUndo=false
    private var canRedo=false
    private var initialEditContext: Int?=null
    private var lastRedoContext: Int?=null
    private var typedEmail=""
    // The fork predictor is worker-confined. Legacy spelling and correction keep their own advisor.
    private val flickEngines=mutableMapOf<String,FlickPredictionEngine>()
    private fun readPredictionTable(name: String): Map<String,List<String>> =
        assets.open("glide/$name.tsv").bufferedReader().useLines { lines ->
            lines.filter { it.isNotBlank() && !it.startsWith('#') }.associate { line ->
                val words=line.split('\t')
                words.first() to words.drop(1)
            }
        }
    private lateinit var clipboardHistory: ClipboardHistory
    private lateinit var clipboardMonitor: ClipboardMonitor
    private var clipPanel: ClipboardPanel?=null
    private var clipShowing=false
    private var clips=emptyList<ClipEntry>()
    @Volatile private var captureAllowed=false
    private var voice: VoiceController?=null
    private var translator: dev.luma.keyboard.translation.KeyboardTranslator?=null
    private var translationContainer: android.widget.LinearLayout?=null
    private var emojiRepository: EmojiRepository? = null
    private var lastShiftAt=0L
    private val editorPort=AndroidEditorPort(
        connection={currentInputConnection},editor={currentInputEditorInfo},
        sendKey={sendDownUpKeyEvents(it)},sendChar={sendKeyChar(it)},onEdit=::recordEditorMutation
    )
    private val session=InputSession(editorPort)
    override fun onCreate() {
        super.onCreate();store=SettingsStore(this)
        session.onCorrectionUndone={word->enqueueLearning(LearningContext.Sample(word,emptyList()),confirmedCorrection=true)}
        learningStore=LearningStore(this)
        scope.launch(Dispatchers.IO) {
            for(first in learningEvents) {
                delay(250)
                val events=mutableListOf(first)
                while(events.size<32){events.add(learningEvents.tryReceive().getOrNull() ?: break)}
                learningStore.recordBatch(events)
            }
        }
        scope.launch {learningStore.state.collect {state ->
            if(state.epoch!=learning.epoch || state.enabled!=learning.enabled)learningContext.reset()
            learning=state;requestAdvice()
        }}
        clipboardHistory=ClipboardHistory(this)
        clipboardMonitor=ClipboardMonitor(this,clipboardHistory,::refreshPasteAvailability){
            captureAllowed && preferences.options.clipboardEnabled && !session.policy.noLearning
        }
        scope.launch { clipboardHistory.entries.collect { clips=it;clipPanel?.show(it);if(!clipShowing)requestAdvice() } }
        scope.launch { while(isActive) { delay(60000);withContext(Dispatchers.IO){clipboardHistory.prune()} } }
        scope.launch { PersonalDictionary(this@LumaInputMethodService).entries.collect { personalWords=it } }
        scope.launch { store.preferences.collect { p ->
            val changed=p.language!=preferences.language
            if(changed) { learningContext.reset();flickCycle=null;session.finish();clearConversion();showLetters();session.language=p.language;generation++ }
            val inkChanged=p.handwritingTag!=preferences.handwritingTag
            preferences=IBBKeyFeatures.keyboardPreferences(p);session.autoCap=p.autoCap && !p.language.kana && p.language!=InputLanguage.CHINESE_PINYIN;session.doubleSpace=p.doubleSpace;session.autoSpacePunctuation=p.options.autoSpacePunctuation;session.deleteOfferedWord=p.options.deleteGlideWord;session.composeWords=p.language.glideTag!=null;session.directWrite=p.options.directTyping
            clipboardMonitor.update(p.options.clipboardEnabled,p.options.clipboardScreenshots,p.options.topToolbar)
            refreshPasteAvailability()
            if(!p.options.voiceEnabled && voice?.showing==true)showLetters()
            if(!p.options.clipboardEnabled && clipShowing)showLetters()
            if(!p.options.capsLock && session.capsLock)session.shift(false)
            session.refreshCaps();updateUi()
            requestAdvice()
            if(p.language.glideTag!=null) scope.launch(worker) { loadWords(p.language);if(p.options.smartTouch)loadNextKeyModel(p.language) }
            requestTouchPriors()
            if(inkChanged && inkShowing) prepareInk()
        } }
        scope.launch {
            emojiRepository=withContext(Dispatchers.IO) { EmojiRepository.load(this@LumaInputMethodService) }
            keyboard?.repository=emojiRepository
        }
    }
    override fun onCreateInputView(): View {
        translator?.close();translator=null;translationContainer=null
        if(Build.VERSION.SDK_INT>=28)window?.window?.let { imeWindow ->
            val params=imeWindow.attributes
            params.layoutInDisplayCutoutMode=if(Build.VERSION.SDK_INT>=30)android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS else android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            imeWindow.attributes=params
            if(Build.VERSION.SDK_INT>=30)imeWindow.setDecorFitsSystemWindows(false)
        }
        val root=ImeInsetFrame(this);rootView=root;appliedDark=null;appliedSurface=null;appliedStyle=null
        val keys=IosKeyboardView(this);keyboard=keys;keys.setTouchPriorSource { currentTouchPriors() }
        keys.repository=emojiRepository;keys.onKey=::handleKey;keys.onFeedback=::feedback;keys.onGlide=::handleGlide
        keys.onFlickWord=::acceptFlickWord
        keys.onDismissRequested={ if(preferences.options.swipeToDismiss && isInputViewShown)requestHideSelf(0) }
        root.addView(keys,FrameLayout.LayoutParams(-1,-2))
        val ink=HandwritingPanel(this);inkPanel=ink;ink.visibility=View.GONE
        ink.onAction=::handleInkAction;ink.onInk=::handleInk
        root.addView(ink,FrameLayout.LayoutParams(-1,-2))
        val clipboard=ClipboardPanel(this);clipPanel=clipboard;clipboard.visibility=View.GONE;clipboard.onAction=::handleClipboard
        clipboard.onImage={ entry,view -> scope.launch {
            val bitmap=withContext(Dispatchers.IO) { runCatching {
                val uri=clipboardHistory.imageUri(entry) ?: return@runCatching null
                if(Build.VERSION.SDK_INT>=29)contentResolver.loadThumbnail(uri,android.util.Size(128,128),null)else contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it,null,android.graphics.BitmapFactory.Options().apply { inSampleSize=8 }) }
            }.getOrNull() }
            if(view.tag==entry.id && bitmap!=null)view.setImageBitmap(bitmap)
        } }
        root.addView(clipboard,FrameLayout.LayoutParams(-1,-2))
        voice?.close()
        val speaking=VoiceController(this,scope,{generation},{session.policy.compose && !session.policy.noLearning && preferences.options.voiceEnabled},{text,language ->
            val cjk=language.kana || language==InputLanguage.CHINESE_PINYIN
            var content=if(cjk)text.replace(" ","")else text.trim()
            if(preferences.autoCap && session.shifted && !cjk)content=content.replaceFirstChar { it.titlecase() }
            if(!cjk && currentInputConnection?.getTextBeforeCursor(1,0)?.lastOrNull()?.isWhitespace()==false)session.insertLiteral(" ")
            session.insertLiteral(content+if(cjk)""else" ");updateUi()
        },{showLetters()})
        voice=speaking;speaking.view.visibility=View.GONE;root.addView(speaking.view,FrameLayout.LayoutParams(-1,-2))
        ImePerformance.attach(keys,window?.window)
        inkShowing=false;updateUi();return root
    }
    override fun onStartInput(attribute: EditorInfo?,restarting: Boolean) {
        super.onStartInput(attribute,restarting)
        captureAllowed=false
        generation++;flickCycle=null;typedEmail="";canUndo=false;canRedo=false
        initialEditContext=null;lastRedoContext=null
        inkRequest++;inkJob?.cancel();clearConversion();showLetters()
        session.reset(EditorPolicy(attribute?.inputType ?: 0,attribute?.imeOptions ?: 0))
        learningContext.reset();learningCursor=attribute?.initialSelEnd ?: -1
        selectionCollapsed=attribute?.initialSelStart==attribute?.initialSelEnd
        hasSelection=(attribute?.initialSelStart ?: -1)>=0 && (attribute?.initialSelEnd ?: -1)>=0 && !selectionCollapsed
        clipboardHasContent=false
        selectionStart=attribute?.initialSelStart ?: -1;selectionEnd=attribute?.initialSelEnd ?: -1;trackpad=null
        session.autoCap=preferences.autoCap && !preferences.language.kana && preferences.language!=InputLanguage.CHINESE_PINYIN;session.doubleSpace=preferences.doubleSpace
        if(session.language!=preferences.language) session.language=preferences.language
        adviceRaw="";advice=WordAdvice(emptyList());lastShiftAt=0;keyboard?.resetTouchState();updateUi()
    }
    override fun onStartInputView(info: EditorInfo?,restarting: Boolean) {
        super.onStartInputView(info,restarting)
        if(IBBKeyFeatures.allowsEditingTools(session.policy) && !canUndo && !canRedo)initialEditContext=editorPort.editContext()
        refreshPasteAvailability();session.refreshCaps();updateUi();requestAdvice()
    }
    override fun onFinishInput() { finishLearning();flickCycle=null;voice?.close();generation++;inkRequest++;session.finish();clearConversion();keyboard?.resetTouchState();super.onFinishInput() }
    override fun onFinishInputView(finishingInput: Boolean) { finishLearning();flickCycle=null;captureAllowed=false;showLetters();inkRequest++;session.finish();clearConversion();keyboard?.resetTouchState();super.onFinishInputView(finishingInput) }
    override fun onWindowShown() { super.onWindowShown();refreshPasteAvailability();updateUi();requestAdvice() }
    override fun onWindowHidden() { captureAllowed=false;clearFlickWords();showLetters();super.onWindowHidden() }
    override fun onEvaluateFullscreenMode() = false
    override fun onUpdateSelection(oldSelStart: Int,oldSelEnd: Int,newSelStart: Int,newSelEnd: Int,candidatesStart: Int,candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart,oldSelEnd,newSelStart,newSelEnd,candidatesStart,candidatesEnd)
        selectionCollapsed=newSelStart==newSelEnd || session.policy.url && session.directIntact(newSelStart,newSelEnd)
        hasSelection=newSelStart>=0 && newSelEnd>=0 && !selectionCollapsed
        val externalMove=!selectionCollapsed || newSelEnd!=learningCursor && (newSelStart!=oldSelStart || newSelEnd!=oldSelEnd)
        if(newSelStart!=newSelEnd || newSelEnd!=learningCursor) {
            val raw=session.compositionText
            if(!selectionCollapsed || learningContext.previous!=null &&
                !learningContext.stillAtBoundary(editorPort.beforeCursor(140+raw.length),raw))learningContext.reset()
            if(!selectionCollapsed || '@' in typedEmail && editorPort.beforeCursor(typedEmail.length)!=typedEmail)typedEmail=""
            val cycle=flickCycle
            if(cycle!=null && (!selectionCollapsed || !flickCycleIntact(cycle)))flickCycle=null
        }
        learningCursor=newSelEnd;selectionStart=newSelStart;selectionEnd=newSelEnd
        // Direct-typed words have no composing span (candidates = -1): verify the editor text instead of span positions.
        // Browsers inline-autocomplete by selecting a suffix right after the composing word: that is not a cursor move.
        val inlineAutocomplete=candidatesEnd>=0 && newSelStart==candidatesEnd && newSelEnd>newSelStart
        val moved=if(session.directWord)!session.directIntact(newSelStart,newSelEnd)else !inlineAutocomplete && (newSelStart!=candidatesEnd || newSelEnd!=candidatesEnd)
        if(session.compositionText.isNotEmpty() && moved) { session.selectionChanged();clearConversion() }
        if(session.compositionText.isEmpty()) {
            if(oldSelStart!=newSelStart || oldSelEnd!=newSelEnd)session.allowContextEdit()
            session.refreshCaps()
        }
        updateUi()
        if(externalMove && (preferences.language.supportsFlickWords || session.policy.email)) {
            clearFlickWords()
            requestAdvice()
        }
    }
    override fun onKeyDown(keyCode: Int,event: KeyEvent?): Boolean {
        if(keyCode==KeyEvent.KEYCODE_BACK && translator!=null) {showLetters();updateUi();return true}
        if(keyCode==KeyEvent.KEYCODE_BACK && voice?.showing==true) { showLetters();return true }
        if(keyCode==KeyEvent.KEYCODE_BACK && clipShowing) { showLetters();return true }
        if(keyCode==KeyEvent.KEYCODE_BACK && inkShowing) { showLetters();return true }
        if(keyCode==KeyEvent.KEYCODE_BACK && keyboard?.closePanel()==true) return true
        return super.onKeyDown(keyCode,event)
    }
    private fun handleKey(key: String) {
        val started=ImePerformance.beginKey()
        try {if(translator!=null)translator?.handle(key)else editorPort.batchEdit { processKey(key) }} finally { ImePerformance.endKey(started) }
    }
    private fun processKey(key: String) {
        if(selectingPinyin) { if(queuedKeys.size<128)queuedKeys.addLast(key);return }
        if(key!="SHIFT") {
            flickCycle=null
            clearFlickWords()
        }
        val letter=key.singleOrNull()?.isLetter()==true
        val vniMark=preferences.language==InputLanguage.VNI && key.length==1 && key[0] in '0'..'9' && session.compositionText.isNotEmpty()
        val emailChar=key.removePrefix("LITERAL:").singleOrNull()?.takeIf(EmailCompletions::character)
        val insideTypedEmail='@' in typedEmail
        val literalEmail=EmailCompletions.allowed(session.policy) && insideTypedEmail && emailChar!=null
        trackTypedEmail(key,emailChar,vniMark)
        if(literalEmail) {
            val char=requireNotNull(emailChar)
            if(session.insertLiteral(if(session.shifted)char.uppercaseChar().toString() else char.toString())) {
                if(learningCursor>=0)learningCursor++
            }
            updateUi();requestAdvice()
            return
        }
        val punctuation=key.length==1 && key[0] in ".!?;,:"
        if(punctuation && session.compositionText.isNotEmpty()) {
            learningContext.boundary(session.compositionText)
            enqueueLearning(learningContext.confirmPending())
        }
        if(key !in listOf("SPACE","SHIFT","RETURN") && !letter && !vniMark && !key.startsWith("CANDIDATE:") &&
            (key!="DELETE" || session.compositionText.isEmpty()))learningContext.reset()
        val now=SystemClock.uptimeMillis()
        if(key=="TRANSLATE"){openTranslation();return}
        if(key.startsWith("EDIT_")){editCurrentField(key);return}
        if(key.startsWith("CANDIDATE:")) {
            val parts=key.split(':',limit=3);val index=parts.getOrNull(1)?.toIntOrNull() ?: return
            val expected=candidates.getOrNull(index)
            if(parts.getOrNull(2)==expected)selectCandidate(index)
            return
        }
        if(key!="SHIFT")conversionRequest++ // A delayed decode must never insert after a later key or field change.
        if(key=="VOICE") {
            if(!session.policy.compose || session.policy.noLearning || !preferences.options.voiceEnabled)return
            session.finish();clearConversion();showLetters();keyboard?.visibility=View.GONE;voice?.view?.visibility=View.VISIBLE;voice?.open(preferences.language);return
        }
        if(key=="CLIPBOARD") {
            if(session.policy.noLearning || !preferences.options.clipboardEnabled)return
            session.finish();clearConversion();showLetters();clipShowing=true;keyboard?.visibility=View.GONE;clipPanel?.visibility=View.VISIBLE;clipPanel?.show(clips)
            scope.launch(Dispatchers.IO){clipboardHistory.prune()};return
        }
        if(key=="HANDWRITING") {
            if(preferences.language!=InputLanguage.CHINESE_PINYIN || !session.policy.compose)return
            session.finish();clearConversion();inkShowing=true;keyboard?.visibility=View.GONE;inkPanel?.visibility=View.VISIBLE;prepareInk();return
        }
        if(session.policy.compose && (preferences.language.kana || preferences.language==InputLanguage.CHINESE_PINYIN) && handleConversionKey(key)) { updateUi();return }
        if(conversionRaw.isNotEmpty() && key!="SHIFT") { session.finish();clearConversion() }
        if(candidateKind=="glide" && key !in listOf("SHIFT","FINISH","CURSOR_START")) { candidates=emptyList();candidateKind="";keyboard?.setCandidates(emptyList()) }
        if(key!="SHIFT") lastShiftAt=0
        val coreStarted=ImePerformance.beginKey()
        when {
            key=="SHIFT" -> { session.shift(preferences.options.capsLock && lastShiftAt>0 && now-lastShiftAt<300);lastShiftAt=if(session.capsLock) 0 else now }
            key=="DELETE" -> {
                val length=session.compositionText.length
                session.delete()
                if(learningCursor>=0 && length>0)learningCursor+=session.compositionText.length-length
            }
            key=="SPACE" -> if(!acceptBoundary(now))return
            key=="RETURN" -> {
                enqueueLearning(learningContext.confirmPending())
                val word=session.compositionText
                session.enter()
                if(word.isNotEmpty()) {
                    learningContext.boundary(word)
                    enqueueLearning(learningContext.confirmPending())
                }
                learningContext.reset()
            }
            key=="LANG" -> {
                val language=EnabledLanguages.next(session.language,preferences.enabledLanguages)
                session.language=language;preferences=preferences.copy(language=language)
                generation++;clearConversion();showLetters();session.autoCap=preferences.autoCap && !language.kana && language!=InputLanguage.CHINESE_PINYIN;session.composeWords=language.glideTag!=null;session.refreshCaps()
                scope.launch { store.setLanguage(language) }
            }
            key=="PICKER" -> getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            key=="SETTINGS" -> { session.finish();startActivity(Intent(this,SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));requestHideSelf(0) }
            key=="FINISH" -> session.finish()
            key=="CURSOR_START" -> { session.finish();beginTrackpad() }
            key=="CURSOR_END" -> { trackpad=null;trackpadFallback=false;session.selectionChanged() }
            key.startsWith("CURSOR:") -> moveTrackpad(key.substringAfter(':').toIntOrNull() ?: 0)
            key.startsWith("EMOJI:") -> {
                val emoji=key.substringAfter(':');session.insertEmoji(emoji)
                if(!session.policy.noLearning) scope.launch { store.rememberEmoji(emoji) }
            }
            key.startsWith("LITERAL:") -> session.insertLiteral(key.substringAfter(':'))
            else -> {
                val before=session.compositionText.length
                val confirmed=if(before==0 && letter)learningContext.confirmPending() else null
                session.type(key,now)
                if((letter || vniMark) && session.compositionText.isNotEmpty()) {
                    if(learningCursor>=0)learningCursor+=session.compositionText.length-before
                    enqueueLearning(confirmed)
                }
            }
        }
        ImePerformance.endSection(0,coreStarted)
        updateUi()
        if(key!="SHIFT" && key!="PICKER" && key!="SETTINGS"){requestTouchPriors();requestAdvice()}
    }
    private fun toolbarEditorAllowed()=preferences.options.topToolbar && IBBKeyFeatures.allowsEditingTools(session.policy) &&
        translator==null && isInputViewShown && currentInputConnection!=null

    private fun recordEditorMutation() {
        if(!IBBKeyFeatures.allowsEditingTools(session.policy))return
        canUndo=true
        canRedo=false
        lastRedoContext=null
    }

    private fun trackTypedEmail(key: String,char: Char?,vniMark: Boolean) {
        if(!EmailCompletions.allowed(session.policy)){typedEmail="";return}
        when {
            key=="SPACE" || key=="RETURN" || key in listOf(",", ";","!","?") -> confirmTypedEmail()
            key=="SHIFT" -> Unit
            key=="DELETE" -> typedEmail=typedEmail.dropLast(1)
            char!=null && (!vniMark || '@' in typedEmail) && typedEmail.length<EmailCompletions.MAX_TOKEN ->
                typedEmail+=if(session.shifted)char.uppercaseChar() else char
            else -> typedEmail=""
        }
    }

    private fun confirmTypedEmail() {
        val address=typedEmail
        typedEmail=""
        if(!learning.enabled || !learning.emailEnabled || !selectionCollapsed ||
            !EmailCompletions.allowed(session.policy) || !EmailCompletions.valid(address))return
        if(EmailCompletions.token(editorPort.beforeCursor(EmailCompletions.MAX_TOKEN+1))!=address)return
        learningEvents.trySend(LearningEvent("",address,null,learning.epoch,email=true))
    }
    private fun finishLearning() {
        confirmTypedEmail()
        if(selectionCollapsed && TypingMemory.allowed(learning.enabled,session.policy,preferences.language)) {
            val raw=session.compositionText
            if(raw.isNotEmpty() && editorPort.beforeCursor(raw.length)==raw)learningContext.boundary(raw)
            enqueueLearning(learningContext.confirmPending())
        }
        learningContext.reset()
    }

    private fun refreshPasteAvailability() {
        val enabled=toolbarEditorAllowed()
        clipboardHasContent=enabled && runCatching { getSystemService(ClipboardManager::class.java).hasPrimaryClip() }.getOrDefault(false)
        keyboard?.setEditingState(enabled,hasSelection,clipboardHasContent,canUndo,canRedo)
    }

    private fun editCurrentField(key: String) {
        if(!toolbarEditorAllowed())return
        val action=when(key) {
            "EDIT_COPY" -> if(hasSelection)android.R.id.copy else return
            "EDIT_PASTE" -> {
                refreshPasteAvailability()
                if(clipboardHasContent)android.R.id.paste else return
            }
            "EDIT_UNDO" -> if(canUndo)android.R.id.undo else return
            "EDIT_REDO" -> if(canRedo)android.R.id.redo else return
            else -> return
        }
        if(action!=android.R.id.copy) {
            session.selectionChanged()
            clearConversion()
        }
        val isHistory=action==android.R.id.undo || action==android.R.id.redo
        val before=if(isHistory)editorPort.editContext() else null
        val handled=editorPort.editAction(action)
        when(action) {
            android.R.id.paste -> if(handled)recordEditorMutation()
            android.R.id.undo -> {
                val after=editorPort.editContext()
                if(!handled || before!=null && after==before)canUndo=false
                else {
                    if(!canRedo)lastRedoContext=before
                    canRedo=true
                    canUndo=initialEditContext!=null && after!=null && after!=initialEditContext
                }
            }
            android.R.id.redo -> {
                val after=editorPort.editContext()
                if(!handled || before!=null && after==before)canRedo=false
                else {
                    canUndo=true
                    canRedo=lastRedoContext!=null && after!=null && after!=lastRedoContext
                }
            }
        }
        if(action!=android.R.id.copy){updateUi();requestAdvice()}
    }
    private fun matchingPersonal()=personalWords.filter { it.language=="*" || it.language==(preferences.language.glideTag ?: preferences.language.tag.substringBefore('-')) }
    private fun canAutoCorrect(raw: String)=preferences.options.autoCorrection && session.policy.smartTyping &&
        !session.policy.noLearning && preferences.language.glideTag!=null &&
        raw.length >= if(preferences.language.vietnamese)3 else 4

    private fun acceptBoundary(now: Long): Boolean {
        val original=session.compositionText
        val shortcut=if(session.policy.smartTyping && original.isNotEmpty())matchingPersonal().firstOrNull { it.shortcut.isNotBlank() && it.shortcut.equals(original,true) }?.word else null
        val correct=canAutoCorrect(original)
        if(shortcut==null && correct && adviceRaw!=original) {
            val token=conversionRequest;val field=generation;val language=preferences.language;val personal=matchingPersonal();val blocked=preferences.options.blockOffensive
            val memory=activeMemory(language);val epoch=learning.epoch
            val connection=if(language.vietnamese && canReadPredictionContext())currentInputConnection else null
            selectingPinyin=true;adviceJob?.cancel()
            scope.launch {
                val replacement=try {
                    val prior=readPredictionPrior(connection,original).orEmpty()
                    withContext(worker) {
                        loadWords(language)
                        val context=currentCoroutineContext()
                        correctWord(original,language,prior,personal,memory,blocked) { context.ensureActive() }
                    }
                } catch(cancel: CancellationException) { throw cancel } catch(_: Exception) { null }
                if(token!=conversionRequest || field!=generation || original!=session.compositionText)return@launch
                val follow=queuedKeys.toList();queuedKeys.clear();selectingPinyin=false
                commitBoundary(original,replacement.takeIf { epoch==learning.epoch && canAutoCorrect(original) },now)
                updateUi();requestAdvice();follow.forEach(::handleKey)
            }
            return false
        }
        val replacement=shortcut ?: if(correct && adviceRaw==original)advice.correction else null
        commitBoundary(original,replacement,now)
        return true
    }
    private fun commitBoundary(original: String,replacement: String?,now: Long) = editorPort.batchEdit {
        if(replacement!=null && replacement!=original)session.offerWord(replacement)
        session.type(" ",now)
        rememberWordBoundary(replacement ?: original,original.length)
        if(replacement==null || replacement==original)enqueueLearning(learningContext.confirmPending())
        if(replacement!=null && replacement!=original)session.rememberCorrection(original,replacement)
    }
    private fun rememberWordBoundary(word: String,originalLength: Int) {
        if(learningCursor>=0)learningCursor+=word.length+1-originalLength
        if(TypingMemory.allowed(learning.enabled,session.policy,preferences.language))learningContext.boundary(word)else learningContext.reset()
    }
    private fun enqueueLearning(confirmed: LearningContext.Sample?,confirmedCorrection: Boolean=false) {
        if(confirmed==null || !TypingMemory.allowed(learning.enabled,session.policy,preferences.language))return
        learningEvents.trySend(LearningEvent(preferences.language.glideTag!!,confirmed.word,confirmed.context.lastOrNull(),
            learning.epoch,confirmedCorrection,confirmed.context))
    }
    private fun requestAdvice(confirmedPrefix: String?=null) {
        val tick=ImePerformance.beginKey()
        try { scheduleAdvice(confirmedPrefix) } finally { ImePerformance.endSection(2,tick) }
    }
    private fun canReadPredictionContext() =
        preferences.language.supportsFlickWords &&
            IBBKeyFeatures.allowsFlick(session.policy) && selectionCollapsed && isInputViewShown
    private fun canFlickWords() = preferences.options.flickWords && canReadPredictionContext()
    private fun canSuggestEmail()=preferences.options.flickWords && selectionCollapsed &&
        EmailCompletions.allowed(session.policy) && isInputViewShown
    private fun activeMemory(language: InputLanguage)=if(TypingMemory.allowed(learning.enabled,session.policy,language))
        learning.memory else TypingMemory()

    // The editor may be in another process. Keep its round trip off the rendering thread.
    private suspend fun readPredictionPrior(connection: InputConnection?,raw: String): List<String>? {
        if(connection==null)return null
        return withContext(Dispatchers.IO) {
            predictionPrior(connection.getTextBeforeCursor(96+raw.length,0)?.toString(),raw)
        }
    }
    private fun predictionPrior(before: String?,raw: String): List<String>? =
        before?.takeIf {it.endsWith(raw)}?.dropLast(raw.length)
            ?.takeIf {it.isEmpty() || it.last().isWhitespace()}?.let(PredictionContext::priorWords)

    private fun flickEngine(tag: String)=flickEngines.getOrPut(tag) {
        FlickPredictionEngine(lexicon,readPredictionTable("$tag-next"),PhrasePredictions(readPredictionTable("$tag-phrases")))
    }

    private fun correctWord(raw: String,language: InputLanguage,prior: List<String>,personal: List<PersonalWord>,
        memory: TypingMemory,blocked: Boolean,checkActive: ()->Unit): String? =
        if(language.vietnamese)flickEngine("vi").correctVietnamese(raw,prior,personal,memory,blocked)
        else wordAdvisor?.advise(raw,personal,blocked,checkActive)?.correction

    private fun clearFlickWords() {
        if(flickWords.isEmpty())return
        flickWords=emptyList()
        flickContext=null
        keyboard?.setFlickWords(emptyList())
    }

    private fun scheduleAdvice(confirmedPrefix: String?) {
        adviceJob?.cancel()
        val flickEnabled=canFlickWords()
        val emailEnabled=canSuggestEmail()
        if(!flickEnabled && !emailEnabled)clearFlickWords()
        if(translator!=null || selectingPinyin || voice?.showing==true || inkShowing || clipShowing)return
        val o=preferences.options
        if(!session.policy.smartTyping && !flickEnabled && !emailEnabled)return
        if(candidateKind=="glide") { refreshGlideFlicks();return }
        val raw=session.compositionText
        val language=preferences.language;val field=generation;val token=++conversionRequest
        val correct=canAutoCorrect(raw)
        if(!flickEnabled && !emailEnabled && !correct && !o.checkSpelling)return
        val personal=if(session.policy.url)emptyList() else matchingPersonal()
        val memory=activeMemory(language)
        val addresses=if(learning.enabled && learning.emailEnabled)learning.emails else emptyList()
        val emailField=session.policy.email
        val reservedKey=flickCycle?.key
        val previous=learningContext.previous;val epoch=learning.epoch
        adviceJob=scope.launch {
            if(raw.length>2 || raw.isNotEmpty() && !flickEnabled)delay(24) else if(flickEnabled)yield()
            val needsPrior=flickEnabled || correct && language.vietnamese
            val connection=if((needsPrior || emailEnabled) && field==generation && token==conversionRequest)currentInputConnection else null
            val before=confirmedPrefix ?: connection?.let {withContext(Dispatchers.IO){it.getTextBeforeCursor(255+raw.length,0)?.toString()}}
            val prior=predictionPrior(before,raw)
            val emailPrefix=if(emailEnabled)EmailCompletions.token(before.orEmpty()) else ""
            val emailOffers=if(emailEnabled)EmailCompletions.suggest(emailPrefix,addresses,emailField) else emptyList()
            val (result,predictions)=withContext(worker) {
                if(emailOffers.isNotEmpty() || '@' in emailPrefix || emailField)return@withContext WordAdvice(emptyList()) to emailOffers
                val tag=language.glideTag ?: return@withContext WordAdvice(emptyList()) to emptyList<FlickWord>()
                val jobContext=currentCoroutineContext()
                loadWords(language)
                val spelling=if(o.checkSpelling && raw.isNotEmpty() && !session.policy.url)
                    contextualAdvisor?.advise(raw,personal,memory,tag,previous,o.blockOffensive) { jobContext.ensureActive() }
                else null
                val replacement=if(correct)correctWord(raw,language,prior.orEmpty(),personal,memory,o.blockOffensive) {
                    jobContext.ensureActive()
                } else null
                jobContext.ensureActive()
                val flick=if(flickEnabled && (prior!=null || raw.isNotEmpty())) {
                    flickEngine(tag).predict(raw,prior.orEmpty(),personal,memory,tag,o.blockOffensive,reservedKey)
                } else emptyList()
                (spelling ?: WordAdvice(emptyList())).copy(correction=replacement) to flick
            }
            if(field!=generation || token!=conversionRequest || epoch!=learning.epoch || session.compositionText!=raw)return@launch
            adviceRaw=if(correct)raw else "";advice=result
            val cycle=flickCycle?.suggestion
            flickWords=if(predictions.any {it.email!=null})predictions.takeIf {canSuggestEmail()}.orEmpty()
                else if(!canFlickWords())emptyList() else if(cycle==null)predictions
                else listOf(cycle)+predictions.filterNot {it.key==cycle.key}
            flickRaw=raw
            flickContext=prior.takeIf {flickWords.isNotEmpty()}
            keyboard?.setFlickWords(flickWords,if(emailOffers.isNotEmpty())"" else raw)
            if(o.checkSpelling && raw.isNotEmpty() && !session.directWord && !session.policy.url && '@' !in emailPrefix && emailOffers.isEmpty()) {
                val marked=android.text.SpannableString(raw)
                if(result.misspelled)marked.setSpan(android.text.style.SuggestionSpan(this@LumaInputMethodService,result.words.filterNot { it==raw }.toTypedArray(),android.text.style.SuggestionSpan.FLAG_MISSPELLED or android.text.style.SuggestionSpan.FLAG_EASY_CORRECT),0,raw.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                currentInputConnection?.setComposingText(marked,1)
            }
        }
    }
    /** Snapshot the text around the selection once per gesture; moves are then exact setSelection calls. */
    private fun beginTrackpad() {
        trackpad=null;trackpadFallback=false
        val ic=currentInputConnection ?: return
        if(session.policy.raw || session.policy.password){trackpadFallback=true;return}
        trackpad=runCatching { snapshotTrackpad(ic) }.getOrNull()
        if(trackpad==null)trackpadFallback=true
    }
    private fun snapshotTrackpad(ic: android.view.inputmethod.InputConnection): TrackpadCursor? {
        val window=4000
        if(Build.VERSION.SDK_INT>=31) ic.getSurroundingText(window,window,0)?.let { around ->
            if(around.offset>=0 && around.selectionStart>=0 && around.selectionEnd>=0)
                return TrackpadCursor(around.text.toString(),around.offset,around.offset+around.selectionStart,around.offset+around.selectionEnd)
        }
        val extracted=ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest().apply { hintMaxChars=1;hintMaxLines=1 },0)
        val start=if(extracted!=null && extracted.startOffset>=0 && extracted.selectionStart>=0) extracted.startOffset+extracted.selectionStart else selectionStart
        val end=if(extracted!=null && extracted.startOffset>=0 && extracted.selectionEnd>=0) extracted.startOffset+extracted.selectionEnd else selectionEnd
        if(start<0 || end<0)return null
        val low=minOf(start,end);val high=maxOf(start,end)
        val before=ic.getTextBeforeCursor(window,0)?.toString() ?: return null
        val selected=if(high>low) ic.getSelectedText(0)?.toString() ?: return null else ""
        if(selected.length!=high-low || before.length>low)return null
        val after=ic.getTextAfterCursor(window,0)?.toString() ?: return null
        return TrackpadCursor(before+selected+after,low-before.length,start,end)
    }
    private fun moveTrackpad(steps: Int) {
        if(steps==0)return
        val ic=currentInputConnection ?: return
        val cursor=trackpad
        if(cursor!=null) {
            val target=cursor.move(steps)
            if(ic.setSelection(target,target)) {
                selectionStart=target;selectionEnd=target
                // Near the snapshot boundary of a very long text: re-read around the new position.
                if(cursor.atSnapshotEdge) trackpad=runCatching { snapshotTrackpad(ic) }.getOrNull() ?: cursor
                return
            }
            trackpad=null;trackpadFallback=true
        }
        // Restricted editors (terminals, games, some web views): arrow keys never edit text.
        repeat(kotlin.math.abs(steps).coerceAtMost(40)) { session.move(if(steps<0) -1 else 1) }
    }
    private fun clearConversion() {
        clearTouchPriors()
        clearFlickWords()
        adviceJob?.cancel();adviceJob=null
        conversionRequest++;conversionRaw.clear();pinyinCandidates=emptyList()
        selectingPinyin=false;queuedKeys.clear()
        candidates=emptyList();candidateKind="";keyboard?.setCandidates(emptyList())
    }
    private fun showLetters() {
        closeTranslation()
        voice?.close();voice?.view?.visibility=View.GONE
        clipShowing=false;clipPanel?.visibility=View.GONE
        inkShowing=false;inkReady=false;inkRequest++;inkJob?.cancel()
        keyboard?.visibility=View.VISIBLE;inkPanel?.visibility=View.GONE
        inkCandidates=emptyList();inkPanel?.clearInk();inkPanel?.showCandidates(emptyList())
    }
    private fun openTranslation() {
        if(!IBBKeyFeatures.allowsEditingTools(session.policy) || currentInputConnection==null)return
        val keys=keyboard ?: return;val root=rootView ?: return
        learningContext.reset();session.finish();clearConversion();showLetters();captureAllowed=false
        val controller=dev.luma.keyboard.translation.KeyboardTranslator(this,scope,keys,{generation},{raw -> withContext(worker) {runCatching {val decoder=pinyin ?: PinyinDecoder().also {pinyin=it};if(decoder.initialize(this@LumaInputMethodService))decoder.search(raw).map {it.text}else emptyList()}.getOrDefault(emptyList())}},{text ->
            if(!IBBKeyFeatures.allowsEditingTools(session.policy) || translator==null)false
            else editorPort.batchEdit {session.insertLiteral(text)}
        },{showLetters();updateUi();requestAdvice()})
        translator=controller
        val container=android.widget.LinearLayout(this).apply {orientation=android.widget.LinearLayout.VERTICAL}
        translationContainer=container;root.removeView(keys)
        container.addView(controller.view,android.widget.LinearLayout.LayoutParams(-1,-2));container.addView(keys,android.widget.LinearLayout.LayoutParams(-1,-2))
        root.addView(container,FrameLayout.LayoutParams(-1,-2))
        controller.open(preferences,generation);updateUi()
    }
    private fun closeTranslation() {
        val controller=translator ?: return;translator=null;controller.close()
        val keys=keyboard;val container=translationContainer
        if(keys!=null && container!=null){container.removeView(keys);rootView?.removeView(container);rootView?.addView(keys,0,FrameLayout.LayoutParams(-1,-2));keys.translationMode=false;keys.resetTouchState()}
        translationContainer=null
    }
    private fun handleClipboard(action: String) {
        if(action=="CLIP_CLOSE") { showLetters();return }
        if(session.policy.noLearning || !preferences.options.clipboardEnabled)return
        val id=action.substringAfter(':',"")
        when {
            action=="CLIP_CLEAR" -> scope.launch(Dispatchers.IO){clipboardHistory.clear()}
            action.startsWith("CLIP_DELETE:") -> scope.launch(Dispatchers.IO){clipboardHistory.delete(id)}
            action.startsWith("CLIP_PIN:") -> scope.launch(Dispatchers.IO){clipboardHistory.pin(id)}
            action.startsWith("CLIP_PASTE:") -> clips.firstOrNull { it.id==id }?.let(::pasteClip)
        }
    }
    private fun pasteClip(entry: ClipEntry,value: String?=null) {
        learningContext.reset()
        if(session.policy.noLearning || !preferences.options.clipboardEnabled)return
        session.finish()
        if(!entry.image || value!=null)session.insertLiteral(value ?: entry.text)
        else {
            val uri=clipboardHistory.imageUri(entry) ?: return
            val ic=currentInputConnection ?: return;val editor=currentInputEditorInfo ?: return
            val info=InputContentInfoCompat(uri,android.content.ClipDescription("Hình ảnh đã sao chép",arrayOf(entry.mime)),null)
            val success=runCatching { InputConnectionCompat.commitContent(ic,editor,info,InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,null) }.getOrDefault(false)
            if(!success)Toast.makeText(this,"Ứng dụng này không hỗ trợ dán ảnh từ bàn phím",Toast.LENGTH_SHORT).show()
        }
    }
    private fun prepareInk() {
        inkReady=false;inkCandidates=emptyList();inkPanel?.clearInk();inkPanel?.showCandidates(emptyList())
        val tag=preferences.handwritingTag
        val recognizer=handwriting ?: HandwritingRecognizer(this).also { handwriting=it }
        var completed=false
        inkPanel?.status("Đang kiểm tra mô hình viết tay $tag…",false,true)
        recognizer.downloaded(tag,{ ready ->
            completed=true
            if(!inkShowing || preferences.handwritingTag!=tag)return@downloaded
            inkReady=ready
            inkPanel?.status(if(ready) "Viết tay · $tag · Nhận dạng trên máy" else "Viết tay · $tag. Tải một lần, sau đó dùng ngoại tuyến. SDK Google gửi số liệu sử dụng/hiệu năng; xem Quyền riêng tư.",ready)
        },{ message -> completed=true;if(inkShowing && preferences.handwritingTag==tag)inkPanel?.status(message,false) })
        scope.launch { delay(15000);if(!completed && inkShowing && preferences.handwritingTag==tag)inkPanel?.status("Chưa kiểm tra được mô hình $tag. Chạm Tải mô hình để thử lại.",false) }
    }
    private fun handleInkAction(action: String) {
        when {
            action=="INK_CLOSE" -> showLetters()
            action=="INK_DOWNLOAD" -> {
                val tag=preferences.handwritingTag
                inkPanel?.status("Đang tải mô hình $tag…",false,true)
                handwriting?.download(tag,{ if(inkShowing && preferences.handwritingTag==tag)prepareInk() },{ message -> if(inkShowing && preferences.handwritingTag==tag)inkPanel?.status(message,false) })
            }
            action.startsWith("INK_CANDIDATE:") -> {
                if(!inkReady || !session.policy.compose)return
                val word=inkCandidates.getOrNull(action.substringAfter(':').toIntOrNull() ?: -1) ?: return
                session.insertLiteral(word);inkPanel?.clearInk();inkCandidates=emptyList();inkPanel?.showCandidates(emptyList());updateUi()
            }
            else -> handleKey(action)
        }
    }
    private fun handleInk(strokes: List<List<InkSample>>,width: Float,height: Float) {
        val token=++inkRequest;val field=generation;val tag=preferences.handwritingTag
        inkJob?.cancel();inkCandidates=emptyList();inkPanel?.showCandidates(emptyList())
        if(!inkReady || !inkShowing || strokes.isEmpty() || !session.policy.compose || preferences.language!=InputLanguage.CHINESE_PINYIN)return
        inkJob=scope.launch {
            delay(300)
            handwriting?.recognize(tag,strokes,width,height,{ words ->
                if(token==inkRequest && field==generation && inkShowing && session.policy.compose) {
                    inkCandidates=words;inkPanel?.showCandidates(words)
                }
            },{ message -> if(token==inkRequest && inkShowing)inkPanel?.status(message,true) })
        }
    }
    private fun clearTouchPriors() {
        touchJob?.cancel();touchJob=null;touchPriorCache=null
    }
    private fun loadNextKeyModel(language: InputLanguage): NextKeyModel? {
        val tag=language.glideTag ?: return null
        if(nextKeyTag==tag)return nextKeyModel
        loadWords(language)
        return NextKeyModel(lexicon).also {nextKeyModel=it;nextKeyTag=tag}
    }
    /** Only warms the lexicon model off the UI thread; priors themselves are computed at tap time (see currentTouchPriors). */
    private fun requestTouchPriors() {
        clearTouchPriors()
        val language=preferences.language;val tag=language.glideTag ?: return
        if(!preferences.options.smartTouch || nextKeyTag==tag)return
        touchJob=scope.launch(worker) { loadNextKeyModel(language) }
    }
    /** Called by the keyboard view on each letter tap: ~26 binary searches over the lexicon, cached per prefix. */
    private fun currentTouchPriors(): Map<Char,Double> {
        val language=preferences.language;val tag=language.glideTag ?: return emptyMap()
        if(translator!=null || !preferences.options.smartTouch || !session.policy.smartTyping || session.policy.noLearning)return emptyMap()
        val model=nextKeyModel?.takeIf { nextKeyTag==tag } ?: return emptyMap()
        val key=tag+"|"+session.composer.rawText
        touchPriorCache?.let { if(it.first==key)return it.second }
        return runCatching { model.predict(session.composer.rawText,language) }.getOrDefault(emptyMap()).also { touchPriorCache=key to it }
    }
    private fun loadWords(language: InputLanguage) {
        val tag=language.glideTag ?: return
        if(wordsTag==tag)return
        val words=assets.open("glide/$tag.tsv").bufferedReader().useLines { lines ->
            lines.take(20000).mapNotNull { line ->
                val parts=line.split('\t');val frequency=parts.getOrNull(1)?.toFloatOrNull()
                if(frequency==null)null else LexiconWord(parts[0],frequency)
            }.toList()
        }
        lexicon=words;val advisor=WordSuggestions(words);wordAdvisor=advisor;contextualAdvisor=ContextSuggestions(words,advisor);wordsTag=tag
    }
    private fun loadGlide(language: InputLanguage): GlideDecoder? {
        if(language.glideTag==null)return null
        loadWords(language)
        if(glideLanguage?.glideTag==language.glideTag && glideLanguage?.letterRows==language.letterRows)return glideDecoder
        return GlideDecoder(language,lexicon).also { glideLanguage=language;glideDecoder=it }
    }
    private fun handleGlide(stroke: List<StrokePoint>) {
        clearFlickWords()
        translator?.let {controller ->controller.glide(stroke) {language,points ->withContext(worker){runCatching {loadGlide(language)?.decode(points).orEmpty()}.getOrDefault(emptyList())}};return}
        learningContext.reset()
        if(!preferences.glide || !session.policy.smartTyping || preferences.language.glideTag==null)return
        val language=preferences.language;val field=generation;val token=++conversionRequest
        val uppercase=session.shifted;val locked=session.capsLock
        scope.launch {
            val result=withContext(worker) { runCatching { loadGlide(language)?.decode(stroke).orEmpty() }.getOrDefault(emptyList()) }
            if(token!=conversionRequest || field!=generation || language!=preferences.language || !session.policy.smartTyping)return@launch
            if(result.isEmpty()) { Toast.makeText(this@LumaInputMethodService,"Chưa nhận ra từ. Hãy vuốt lại hoặc chạm phím.",Toast.LENGTH_SHORT).show();return@launch }
            val words=result.map { if(locked)it.uppercase() else if(uppercase)it.replaceFirstChar { c -> c.titlecase() } else it }
            // A new gesture accepts the previous word and starts another word.
            session.finish()
            val before=currentInputConnection?.getTextBeforeCursor(1,0)?.toString().orEmpty()
            if(before.isNotEmpty() && !before.last().isWhitespace())session.insertLiteral(" ")
            session.offerWord(words.first(),startDirect=true);candidates=words;candidateKind="glide"
            keyboard?.setCandidates(words);refreshGlideFlicks();updateUi()
        }
    }
    private fun refreshGlideFlicks() {
        flickRaw=session.compositionText
        flickContext=emptyList()
        flickWords=if(canFlickWords())FlickWord.glideAlternatives(flickRaw,candidates) else emptyList()
        keyboard?.setFlickWords(flickWords)
    }
    private fun handleConversionKey(key: String): Boolean {
        val isPinyin=preferences.language==InputLanguage.CHINESE_PINYIN
        if(key.length==1 && (key[0].lowercaseChar() in 'a'..'z' || key=="'")) {
            if(conversionRaw.length>=if(isPinyin)39 else 64) { session.finish();clearConversion() }
            conversionRaw.append(key.lowercase());refreshConversion();return true
        }
        if(key=="DELETE" && conversionRaw.isNotEmpty()) {
            conversionRaw.deleteCharAt(conversionRaw.lastIndex);refreshConversion();return true
        }
        if(key=="SPACE" && conversionRaw.isNotEmpty()) {
            val shortcut=matchingPersonal().firstOrNull { it.shortcut.isNotBlank() && it.shortcut==conversionRaw.toString() }
            if(shortcut!=null) { session.offerWord(shortcut.word);session.finish();clearConversion();return true }
            if(isPinyin && pinyinCandidates.isNotEmpty())selectCandidate(0)
            else { if(!isPinyin)session.offerWord(KanaComposer.render(conversionRaw.toString(),preferences.language==InputLanguage.JAPANESE_KATAKANA,true));session.finish();clearConversion() }
            return true
        }
        if(key=="RETURN" && conversionRaw.isNotEmpty()) {
            if(!isPinyin)session.offerWord(KanaComposer.render(conversionRaw.toString(),preferences.language==InputLanguage.JAPANESE_KATAKANA,true))
            session.enter();clearConversion();return true
        }
        if(key=="SHIFT")return false
        if(conversionRaw.isNotEmpty()) { session.finish();clearConversion() }
        return false
    }
    private fun refreshConversion() {
        val raw=conversionRaw.toString();val language=preferences.language
        val token=++conversionRequest;val field=generation
        if(raw.isEmpty()) { session.offerWord("");clearConversion();return }
        if(language.kana) {
            session.offerWord(KanaComposer.render(raw,language==InputLanguage.JAPANESE_KATAKANA))
            candidates=listOf(KanaComposer.render(raw,false,true),KanaComposer.render(raw,true,true),raw).distinct()
            candidateKind="kana";keyboard?.setCandidates(candidates,raw);return
        }
        session.offerWord(raw);pinyinCandidates=emptyList();candidates=emptyList();candidateKind="pinyin";keyboard?.setCandidates(emptyList(),raw)
        scope.launch {
            val result=withContext(worker) {
                runCatching {
                    val decoder=pinyin ?: PinyinDecoder().also { pinyin=it }
                    if(decoder.initialize(this@LumaInputMethodService))decoder.search(raw)else emptyList()
                }.getOrDefault(emptyList())
            }
            if(token!=conversionRequest || field!=generation || raw!=conversionRaw.toString() || language!=preferences.language)return@launch
            pinyinCandidates=result;candidates=result.map { it.text };keyboard?.setCandidates(candidates,raw);updateUi()
        }
    }
    private fun selectCandidate(index: Int) {
        val word=candidates.getOrNull(index) ?: return
        if(!session.policy.compose)return
        if(candidateKind=="glide") { conversionRequest++;session.offerWord(word);refreshGlideFlicks();updateUi();return }
        if(candidateKind=="kana") { session.offerWord(word);session.finish();clearConversion();updateUi();return }
        if(candidateKind!="pinyin")return
        val candidate=pinyinCandidates.getOrNull(index) ?: return
        val token=++conversionRequest;val field=generation;val raw=conversionRaw.toString()
        selectingPinyin=true
        scope.launch {
            val chosen=withContext(worker) { runCatching { pinyin?.choose(candidate.id) }.getOrNull() }
            if(token!=conversionRequest || field!=generation || raw!=conversionRaw.toString())return@launch
            val follow=queuedKeys.toList()
            if(chosen!=null && chosen.first.isNotEmpty())session.offerWord(chosen.first)
            session.finish();clearConversion()
            if(chosen!=null && chosen.second.isNotEmpty()) { conversionRaw.append(chosen.second);refreshConversion() }
            updateUi()
            follow.forEach(::handleKey)
        }
    }
    private fun acceptFlickWord(suggestion: FlickWord): Boolean {
        if(translator!=null || selectingPinyin || suggestion !in flickWords || flickRaw!=session.compositionText)return false
        suggestion.email?.let {offer->
            if(!canSuggestEmail() || EmailCompletions.token(editorPort.beforeCursor(EmailCompletions.MAX_TOKEN+1))!=offer.prefix ||
                currentInputConnection?.getTextAfterCursor(1,0)?.firstOrNull()?.let(EmailCompletions::character)==true)return false
            if(!editorPort.batchEdit {session.insertLiteral(offer.suffix)})return false
            typedEmail=""
            learningContext.reset()
            clearFlickWords();updateUi();requestAdvice()
            return true
        }
        if(!canFlickWords())return false
        val cycle=flickCycle
        if(cycle!=null && suggestion==cycle.suggestion) {
            if(!flickCycleIntact(cycle))return false
            val next=cycle.copy(current=cycle.next)
            if(!editorPort.replaceBefore(cycle.written,next.written))return false
            if(learningCursor>=0)learningCursor+=next.written.length-cycle.written.length
            if(TypingMemory.allowed(learning.enabled,session.policy,preferences.language))learningContext.replacePending(suggestion.word)
            showFlickCycle(next)
            requestAdvice(next.anchor+next.written)
            return true
        }
        val raw=session.compositionText
        val before=editorPort.beforeCursor(140+raw.length)
        if(!before.endsWith(raw) || (raw.isEmpty() && before.lastOrNull()?.isWhitespace()==false))return false
        if(candidateKind=="glide") {
            val index=candidates.indexOf(suggestion.word)
            if(index<0)return false
            editorPort.batchEdit { selectCandidate(index) }
            return true
        }
        if(flickContext!=null && predictionPrior(before,raw)!=flickContext)return false
        fun withCase(word: String)=when {
            session.capsLock -> word.uppercase(Locale.ROOT)
            session.shifted -> word.replaceFirstChar { it.titlecase(Locale.ROOT) }
            else -> word
        }
        val variants=(listOf(suggestion.word)+suggestion.alternatives).map(::withCase).distinct()
        return editorPort.batchEdit {
            val word=variants.first()
            if(!acceptTypingWord(word))return@batchEdit false
            val prefix=before.dropLast(raw.length)
            flickCycle=null
            if(variants.size>1)showFlickCycle(FlickCycle(suggestion.key,variants,0,prefix))
            requestAdvice("$prefix$word ")
            true
        }
    }

    private fun flickCycleIntact(cycle: FlickCycle): Boolean {
        val expected=cycle.anchor+cycle.written
        return editorPort.beforeCursor(expected.length)==expected
    }
    private fun showFlickCycle(cycle: FlickCycle) {
        flickCycle=cycle
        flickRaw=""
        flickWords=listOf(cycle.suggestion)+flickWords.filterNot {it.key==cycle.key}
        keyboard?.setFlickWords(flickWords)
    }

    private fun acceptTypingWord(word: String): Boolean {
        val original=session.compositionText
        if(!session.acceptSuggestion(word))return false
        enqueueLearning(learningContext.confirmPending())
        lastShiftAt=0
        if(' ' !in word)rememberWordBoundary(word,original.length)
        else {
            if(learningCursor>=0)learningCursor+=word.length+1-original.length
            if(TypingMemory.allowed(learning.enabled,session.policy,preferences.language)) {
                for(token in word.split(' ')) {
                    learningContext.boundary(token)
                    enqueueLearning(learningContext.confirmPending())
                }
            } else learningContext.reset()
        }
        clearConversion()
        updateUi()
        return true
    }
    private fun updateUi() {
        val tick=ImePerformance.beginKey()
        try { applyUi() } finally { ImePerformance.endSection(1,tick) }
    }
    private var appliedStyle: Pair<Boolean,Boolean>?=null
    /** iOS 26: rounded top corners (app shows through the IME window outside them) and a blurred backdrop where supported. */
    private fun applyGlass(enabled: Boolean) {
        val root=rootView ?: return
        val radius=if(enabled)22f*resources.displayMetrics.density else 0f
        root.outlineProvider=object: android.view.ViewOutlineProvider() {
            // All four corners: the bottom pair follows the rounded display like iOS 26.
            override fun getOutline(view: View,outline: android.graphics.Outline) { outline.setRoundRect(0,0,view.width,view.height,radius) }
        }
        root.clipToOutline=enabled;root.invalidateOutline()
        if(Build.VERSION.SDK_INT>=31) runCatching {
            val w=window?.window ?: return@runCatching
            val blur=enabled && getSystemService(android.view.WindowManager::class.java).isCrossWindowBlurEnabled
            w.setBackgroundBlurRadius(if(blur)(28*resources.displayMetrics.density).toInt() else 0)
            keyboard?.glass=blur
        }
        if(Build.VERSION.SDK_INT<31 || !enabled)keyboard?.glass=false
        root.setBackgroundColor(keyboard?.surfaceColor ?: Color.TRANSPARENT)
        glassPanels()
    }
    /** Panels drop their own opaque fill so the translucent root tint and blur show through. */
    private fun glassPanels() {
        if(keyboard?.glass!=true)return
        inkPanel?.setBackgroundColor(Color.TRANSPARENT);clipPanel?.setBackgroundColor(Color.TRANSPARENT);voice?.view?.setBackgroundColor(Color.TRANSPARENT)
    }
    private fun applyUi() {
        captureAllowed=translator==null && isInputViewShown && !session.policy.noLearning && preferences.options.clipboardEnabled
        if(translator!=null)translator?.updatePreferences(preferences)
        else keyboard?.updateState(if(session.policy.noLearning) preferences.copy(recentEmoji=emptyList()) else preferences,
            session.policy,session.shifted,session.capsLock,session.shifted && (lastShiftAt>0 || session.capsLock))
        keyboard?.setEditingState(toolbarEditorAllowed(),hasSelection,clipboardHasContent,canUndo,canRedo)
        val dark=preferences.theme.isDark(resources.configuration.uiMode)
        val style=dark to (preferences.options.ios26Style && preferences.theme!=KeyboardTheme.GRAPHITE)
        if(appliedStyle!=style){appliedStyle=style;applyGlass(style.second)}
        val surface=keyboard?.surfaceColor ?: if(dark) Color.rgb(51,51,51) else Color.rgb(213,215,223)
        if(appliedSurface!=surface)rootView?.setBackgroundColor(surface)
        inkPanel?.setPalette(dark)
        clipPanel?.palette(dark)
        voice?.view?.palette(dark)
        glassPanels()
        if(appliedDark!=dark || appliedSurface!=surface)window?.window?.let { w ->
            @Suppress("DEPRECATION")
            w.navigationBarColor=surface
            @Suppress("DEPRECATION")
            w.decorView.systemUiVisibility=if(dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        appliedDark=dark
        appliedSurface=surface
    }
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        if(translator!=null)translator?.relayout()else showLetters()
        super.onConfigurationChanged(newConfig)
        keyboard?.requestLayout();updateUi()
    }
    // Resolved once: feedback runs on every key-down, before the key is processed.
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    @Suppress("DEPRECATION") private val vibrator by lazy { (getSystemService(VIBRATOR_SERVICE) as Vibrator).takeIf { it.hasVibrator() } }
    private val amplitudeControl by lazy { vibrator?.hasAmplitudeControl()==true }
    private var tick: VibrationEffect?=null
    private var tickStrength=-1
    private fun feedback() {
        if(preferences.sound) audio.playSoundEffect(AudioManager.FX_KEY_CLICK,preferences.options.soundVolume/100f)
        if(preferences.haptics) {
            val device=vibrator ?: return
            if(tick==null || tickStrength!=preferences.hapticStrength) {
                tickStrength=preferences.hapticStrength
                tick=VibrationEffect.createOneShot(8,if(amplitudeControl) (tickStrength*255/100).coerceIn(1,255) else VibrationEffect.DEFAULT_AMPLITUDE)
            }
            device.vibrate(tick)
        }
    }
    override fun onDestroy() { captureAllowed=false;translator?.close();translator=null;voice?.close();voice=null;if(::clipboardMonitor.isInitialized)clipboardMonitor.close();scope.cancel();handwriting?.close();worker.close();keyboard=null;inkPanel=null;clipPanel=null;rootView=null;super.onDestroy() }
}
