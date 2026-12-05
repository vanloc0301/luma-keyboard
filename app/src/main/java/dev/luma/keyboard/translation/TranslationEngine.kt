package dev.luma.keyboard.translation

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.*
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TranslationLanguage(val code: String,val label: String)
object TranslationLanguages {
    val all: List<TranslationLanguage> by lazy {
        val locale=Locale.forLanguageTag("vi")
        TranslateLanguage.getAllLanguages().map {TranslationLanguage(it,Locale.forLanguageTag(it).getDisplayLanguage(locale).replaceFirstChar(Char::titlecase))}
            .sortedWith(compareBy<TranslationLanguage> {listOf("vi","en","zh","ja","ru").indexOf(it.code).takeIf {i->i>=0} ?: 99}.thenBy {it.label})
    }
    fun known(code: String)=all.any {it.code==code}
    fun label(code: String)= all.firstOrNull {it.code==code}?.label ?: code

}

/** On-device translation and model downloads. */
interface TranslationEngine: AutoCloseable {
    suspend fun ready(source: String,target: String): Boolean
    suspend fun download(source: String,target: String,wifiOnly: Boolean)
    suspend fun translate(source: String,target: String,text: String): String
    suspend fun downloaded(): Set<String> = emptySet()
}

/**
 * Offline text is split into sentences/lines: the small on-device model drops or merges content on long
 * multi-sentence input, and per-sentence results can be cached while the user keeps typing.
 */
object SentenceSplitter {
    private const val terminators=".!?…。！？"
    /** Pieces concatenate back to exactly [text]. */
    fun split(text: String): List<String> {
        val pieces=mutableListOf<String>();val current=StringBuilder();var i=0
        while(i<text.length) {
            val c=text[i];current.append(c);i++
            val cjk=c in "。！？"
            if(c=='\n' || cjk || (c in terminators && i<text.length && text[i].isWhitespace())) {
                while(i<text.length && text[i].isWhitespace() && text[i]!='\n'){current.append(text[i]);i++}
                if(i<text.length && text[i]=='\n' && c!='\n')continue
                pieces+=current.toString();current.clear()
            }
        }
        if(current.isNotEmpty())pieces+=current.toString()
        return pieces
    }
    suspend fun translate(text: String,translate: suspend (String)->String): String {
        val out=StringBuilder()
        for(piece in split(text)) {
            val core=piece.trim()
            if(core.isEmpty()){out.append(piece);continue}
            val lead=piece.substring(0,piece.indexOf(core[0]))
            val trail=piece.substring(lead.length+core.length)
            out.append(lead).append(translate(core).trim()).append(trail)
        }
        return out.toString()
    }
}

/** Only model downloads/SDK metrics use network. translate() never invokes a cloud text API. */
class LocalTranslationEngine: TranslationEngine {
    private val manager=RemoteModelManager.getInstance()
    private var pair: Pair<String,String>?=null
    private var client: Translator?=null
    private val cache=object: LinkedHashMap<String,String>(64,.75f,true) {override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String,String>?)=size>128}
    private fun client(source: String,target: String): Translator {
        require(source in TranslateLanguage.getAllLanguages() && target in TranslateLanguage.getAllLanguages())
        if(pair!=(source to target)) {client?.close();client=Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build());pair=source to target}
        return client!!
    }
    override suspend fun downloaded(): Set<String> =manager.getDownloadedModels(TranslateRemoteModel::class.java).awaitResult().map {it.language}.toSet()+"en"
    override suspend fun ready(source: String,target: String): Boolean {
        if(source==target)return true
        val installed=downloaded()
        return listOf(source,target).all {it in installed}
    }
    override suspend fun download(source: String,target: String,wifiOnly: Boolean) {
        val conditions=DownloadConditions.Builder().apply {if(wifiOnly)requireWifi()}.build()
        client(source,target).downloadModelIfNeeded(conditions).awaitResult()
    }
    override suspend fun translate(source: String,target: String,text: String): String {
        require(text.length<=TranslationDraft.LIMIT)
        if(source==target)return text
        check(ready(source,target))
        val translator=client(source,target)
        return SentenceSplitter.translate(text) {sentence ->
            val key="$source|$target|$sentence"
            cache[key] ?: translator.translate(sentence).awaitResult().also {cache[key]=it}
        }
    }
    override fun close(){client?.close();client=null;pair=null;cache.clear()}
}

/** Translation preferences live outside DataStore: tiny, read synchronously when the panel opens. Backup is disabled app-wide. */
class TranslationSettings(context: Context) {
    private val prefs=context.applicationContext.getSharedPreferences("translation",Context.MODE_PRIVATE)
    val source get()=prefs.getString("source",null)
    val target get()=prefs.getString("target",null)
    fun recent(source: Boolean)=prefs.getString(if(source)"recentSource" else "recentTarget","").orEmpty().split('|').filter {it.isNotBlank()}
    fun remember(source: String,target: String) {
        fun push(key: String,code: String)=(listOf(code)+prefs.getString(key,"").orEmpty().split('|').filter {it.isNotBlank() && it!=code}).take(4).joinToString("|")
        prefs.edit().putString("source",source).putString("target",target)
            .putString("recentSource",push("recentSource",source)).putString("recentTarget",push("recentTarget",target)).apply()
    }
}

private suspend fun <T> Task<T>.awaitResult(): T=suspendCancellableCoroutine {continuation ->
    addOnSuccessListener {if(continuation.isActive)continuation.resume(it)}
    addOnFailureListener {if(continuation.isActive)continuation.resumeWithException(it)}
    addOnCanceledListener {continuation.cancel()}
}

/** A response is usable only for the exact current text, pair and editor generation. */
class TranslationDraft {
    companion object {const val LIMIT=2000}
    var version=0L;private set
    var field=0L;private set
    var source="vi";private set
    var target="en";private set
    var text="";private set
    var result="";private set
    fun open(field: Long,source: String,target: String){this.field=field;this.source=source;this.target=target;text="";result="";version++}
    fun edit(value: String){text=value.take(LIMIT);result="";version++}
    fun languages(source: String,target: String){this.source=source;this.target=target;result="";version++}
    fun invalidateResult(){result="";version++}
    fun accept(token: Long,field: Long,value: String): Boolean {
        if(token!=version || field!=this.field)return false
        result=value;return true
    }
    fun close(){text="";result="";version++;field=-1}
}
