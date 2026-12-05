package dev.luma.keyboard.settings

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dev.luma.keyboard.engine.*
import dev.luma.keyboard.ibbkey.EmailCompletions
import dev.luma.keyboard.ibbkey.LearnedEmail
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import org.json.JSONArray
import java.io.IOException

private val Context.learningData by preferencesDataStore(name="typing_memory")
data class LearningState(val enabled: Boolean=false,val epoch: Long=0,val memory: TypingMemory=TypingMemory(),
    val emailEnabled: Boolean=true,val emails: List<LearnedEmail> = emptyList())
data class LearningEvent(val language: String,val word: String,val previous: String?,val epoch: Long,
    val confirmedCorrection: Boolean=false,val context: List<String> = emptyList(),val email: Boolean=false)

class LearningStore(context: Context) {
    private val data=context.applicationContext.learningData
    private val enabled=booleanPreferencesKey("enabled")
    private val epoch=longPreferencesKey("epoch")
    private val words=stringPreferencesKey("words")
    private val pairs=stringPreferencesKey("pairs")
    private val transitions=stringPreferencesKey("transitions")
    private val emails=stringPreferencesKey("emails")
    private val emailEnabled=booleanPreferencesKey("email_enabled")
    val state=data.data.catch {if(it is IOException)emit(preferencesOf(enabled to false))else throw it}.map {decode(it)}.flowOn(Dispatchers.Default)
    suspend fun setEnabled(value: Boolean) {data.edit {it[enabled]=value;it[epoch]=(it[epoch] ?: 0)+1}}
    suspend fun setEmailEnabled(value: Boolean) {data.edit {
        it[emailEnabled]=value
        if(!value)it.remove(emails)
        it[epoch]=(it[epoch] ?: 0)+1
    }}
    suspend fun clear() {data.edit {
        it.remove(words);it.remove(pairs);it.remove(transitions);it.remove(emails)
        it[epoch]=(it[epoch] ?: 0)+1
    }}
    suspend fun record(language: String,word: String,previous: String?,expectedEpoch: Long)=recordBatch(listOf(LearningEvent(language,word,previous,expectedEpoch)))
    suspend fun recordBatch(events: List<LearningEvent>) {
        data.edit {p ->
            if(p[enabled]==false)return@edit
            val current=p[epoch] ?: 0
            val accepted=events.take(128).filter {it.epoch==current}
            if(accepted.isEmpty())return@edit
            val prior=decode(p)
            var updated=prior.memory
            var learnedEmails=prior.emails
            accepted.forEach {event->
                if(!event.email)updated=updated.record(event.language,event.word,event.previous,event.confirmedCorrection,event.context)
                else if(prior.emailEnabled && EmailCompletions.valid(event.word)) {
                    val old=learnedEmails.firstOrNull {it.address.equals(event.word,true)}
                    learnedEmails=(listOf(LearnedEmail(event.word,((old?.count ?: 0)+1).coerceAtMost(1000)))+
                        learnedEmails.filterNot {it==old}).sortedByDescending {it.count}.take(EmailCompletions.MAX_SAVED)
                }
            }
            p[words]=JSONArray().apply {updated.words.forEach {put(JSONArray(listOf(it.language,it.word,it.count)))}}.toString()
            p[pairs]=JSONArray().apply {updated.pairs.forEach {put(JSONArray(listOf(it.language,it.previous,it.word,it.count)))}}.toString()
            p[transitions]=JSONArray().apply {updated.transitions.forEach {put(JSONArray(listOf(it.language,it.context,it.word,it.count)))}}.toString()
            if(prior.emailEnabled)p[emails]=JSONArray().apply {learnedEmails.forEach {put(JSONArray(listOf(it.address,it.count)))}}.toString()
        }
    }
    private fun decode(p: Preferences): LearningState {
        val w=runCatching {val a=JSONArray(p[words] ?: "[]");(0 until minOf(a.length(),2000)).mapNotNull {i ->
            val r=a.getJSONArray(i);val word=TypingMemory.cleanWord(r.getString(1)) ?: return@mapNotNull null
            LearnedWord(r.getString(0),word,r.getInt(2).coerceIn(1,1000))}}.getOrDefault(emptyList())
        val b=runCatching {val a=JSONArray(p[pairs] ?: "[]");(0 until minOf(a.length(),4000)).mapNotNull {i ->
            val r=a.getJSONArray(i);val prior=TypingMemory.cleanWord(r.getString(1)) ?: return@mapNotNull null
            val word=TypingMemory.cleanWord(r.getString(2)) ?: return@mapNotNull null
            LearnedPair(r.getString(0),prior,word,r.getInt(3).coerceIn(1,1000))}}.getOrDefault(emptyList())
        val t=runCatching {val a=JSONArray(p[transitions] ?: "[]");(0 until minOf(a.length(),TypingMemory.TRANSITION_LIMIT)).mapNotNull {i ->
            val r=a.getJSONArray(i);val word=TypingMemory.cleanWord(r.getString(2)) ?: return@mapNotNull null
            val context=r.getString(1).takeIf {it.length==24} ?: return@mapNotNull null
            LearnedTransition(r.getString(0),context,word,r.getInt(3).coerceIn(1,1000))}}.getOrDefault(emptyList())
        val e=runCatching {val a=JSONArray(p[emails] ?: "[]");(0 until minOf(a.length(),EmailCompletions.MAX_SAVED)).mapNotNull {i ->
            val r=a.getJSONArray(i);val address=r.getString(0).takeIf(EmailCompletions::valid) ?: return@mapNotNull null
            LearnedEmail(address,r.getInt(1).coerceIn(1,1000))}}.getOrDefault(emptyList())
        return LearningState(p[enabled] ?: true,p[epoch] ?: 0,TypingMemory(w,b,t),p[emailEnabled] ?: true,e)
    }
}
