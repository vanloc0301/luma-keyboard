package dev.luma.keyboard.settings

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dev.luma.keyboard.engine.*
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import org.json.JSONArray
import java.io.IOException

private val Context.learningData by preferencesDataStore(name="typing_memory")
data class LearningState(val enabled: Boolean=false,val epoch: Long=0,val memory: TypingMemory=TypingMemory())
data class LearningEvent(val language: String,val word: String,val previous: String?,val epoch: Long)

class LearningStore(context: Context) {
    private val data=context.applicationContext.learningData
    private val enabled=booleanPreferencesKey("enabled")
    private val epoch=longPreferencesKey("epoch")
    private val words=stringPreferencesKey("words")
    private val pairs=stringPreferencesKey("pairs")
    val state=data.data.catch {if(it is IOException)emit(preferencesOf(enabled to false))else throw it}.map {decode(it)}.flowOn(Dispatchers.Default)
    suspend fun setEnabled(value: Boolean) {data.edit {it[enabled]=value;it[epoch]=(it[epoch] ?: 0)+1}}
    suspend fun clear() {data.edit {it.remove(words);it.remove(pairs);it[epoch]=(it[epoch] ?: 0)+1}}
    suspend fun record(language: String,word: String,previous: String?,expectedEpoch: Long)=recordBatch(listOf(LearningEvent(language,word,previous,expectedEpoch)))
    suspend fun recordBatch(events: List<LearningEvent>) {
        data.edit {p ->
            if(p[enabled]==false)return@edit
            val current=p[epoch] ?: 0
            val accepted=events.take(128).filter {it.epoch==current}
            if(accepted.isEmpty())return@edit
            var updated=decode(p).memory
            accepted.forEach {updated=updated.record(it.language,it.word,it.previous)}
            p[words]=JSONArray().apply {updated.words.forEach {put(JSONArray(listOf(it.language,it.word,it.count)))}}.toString()
            p[pairs]=JSONArray().apply {updated.pairs.forEach {put(JSONArray(listOf(it.language,it.previous,it.word,it.count)))}}.toString()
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
        return LearningState(p[enabled] ?: true,p[epoch] ?: 0,TypingMemory(w,b))
    }
}
