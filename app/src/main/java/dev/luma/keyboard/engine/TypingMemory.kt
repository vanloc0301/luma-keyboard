package dev.luma.keyboard.engine

import java.text.Normalizer
import java.security.MessageDigest
import java.util.Locale

data class LearnedWord(val language: String,val word: String,val count: Int)
data class LearnedPair(val language: String,val previous: String,val word: String,val count: Int)
data class LearnedTransition(val language: String,val context: String,val word: String,val count: Int)

/** Bounded, immutable counts. No sentences, editor contents, application IDs or timestamps. */
data class TypingMemory(
    val words: List<LearnedWord> = emptyList(),
    val pairs: List<LearnedPair> = emptyList(),
    val transitions: List<LearnedTransition> = emptyList()
) {
    fun record(language: String,word: String,previous: String?,confirmedCorrection: Boolean=false,
        context: List<String> = emptyList()): TypingMemory {
        val clean=cleanWord(word) ?: return this
        val prior=previous?.let(::cleanWord)
        val old=words.firstOrNull {it.language==language && it.word==clean}
        val increment=if(confirmedCorrection)3 else 1
        val updated=(words.filterNot {it==old}+LearnedWord(language,clean,((old?.count ?: 0)+increment).coerceAtMost(1000))).sortedByDescending {it.count}.take(2000)
        val nextPairs=if(prior==null)pairs else {
            val pair=pairs.firstOrNull {it.language==language && it.previous==prior && it.word==clean}
            (pairs.filterNot {it==pair}+LearnedPair(language,prior,clean,((pair?.count ?: 0)+1).coerceAtMost(1000))).sortedByDescending {it.count}.take(4000)
        }
        val keys=(2..minOf(3,context.size)).map { contextKey(context.takeLast(it)) }.toSet()
        val nextTransitions=if(keys.isEmpty())transitions else {
            val matching=transitions.filter {it.language==language && it.word==clean && it.context in keys}
            val additions=keys.map {key->LearnedTransition(language,key,clean,
                ((matching.firstOrNull {it.context==key}?.count ?: 0)+1).coerceAtMost(1000))}
            (transitions-matching.toSet()+additions).sortedByDescending {it.count}.take(TRANSITION_LIMIT)
        }
        return TypingMemory(updated,nextPairs,nextTransitions)
    }
    companion object {
        const val TRANSITION_LIMIT=4000
        fun contextKey(words: List<String>): String {
            val digest=MessageDigest.getInstance("SHA-256")
                .digest(words.joinToString("\u0000").toByteArray(Charsets.UTF_8))
            val hex="0123456789abcdef"
            return buildString(24) {
                repeat(12) {index->
                    val value=digest[index].toInt() and 0xff
                    append(hex[value ushr 4])
                    append(hex[value and 0xf])
                }
            }
        }

        fun cleanWord(value: String): String? {
            val word=Normalizer.normalize(value,Normalizer.Form.NFC).lowercase(Locale.ROOT)
            val commonShortWord=word in setOf("a","i","à","ở","ý")
            return word.takeIf {(it.length in 2..32 || commonShortWord) && it.all(Char::isLetter) && !WordSuggestions.offensive(it)}
        }
        fun allowed(enabled: Boolean,policy: EditorPolicy,language: InputLanguage)=enabled && policy.smartTyping && !policy.noLearning && language.glideTag!=null
        fun fold(value: String)=Normalizer.normalize(value.lowercase(Locale.ROOT).replace('đ','d'),Normalizer.Form.NFD).filter {Character.getType(it)!=Character.NON_SPACING_MARK.toInt()}
    }
}

/** A word is confirmed when the user starts the next word or chooses it from suggestions. */
class LearningContext {
    data class Sample(val word: String,val context: List<String>)
    private var history=emptyList<String>()
    val previous get()=history.lastOrNull()
    private var pending: Sample?=null
    fun boundary(word: String) {
        val clean=TypingMemory.cleanWord(word)
        if(clean==null){reset();return}
        pending=Sample(clean,history)
        history=(history+clean).takeLast(3)
    }
    fun confirmPending(): Sample?=pending.also {pending=null}
    fun stillAtBoundary(before: String,raw: String): Boolean =
        history.isNotEmpty() && before.endsWith(raw) &&
            PredictionContext.priorWords(before.dropLast(raw.length)).takeLast(history.size)==history
    fun replacePending(word: String) {
        val clean=TypingMemory.cleanWord(word) ?: return reset()
        val prior=pending ?: return
        pending=prior.copy(word=clean)
        history=(prior.context+clean).takeLast(3)
    }
    fun reset(){history=emptyList();pending=null}
}

/** Accent-insensitive completion and local context reranking; legacy correction remains conservative. */
class ContextSuggestions(words: List<LexiconWord>,private val base: WordSuggestions=WordSuggestions(words)) {
    private val frequencies=words.associate {it.text.lowercase(Locale.ROOT) to it.frequency}
    private val completions=buildMap<String,List<String>> {
        words.sortedByDescending {it.frequency}.forEach {word ->
            val folded=TypingMemory.fold(word.text)
            for(n in 1..minOf(24,folded.length)) {
                val prefix=folded.take(n);val old=get(prefix).orEmpty()
                if(old.size<8 && word.text !in old)put(prefix,old+word.text)
            }
        }
    }
    fun advise(raw: String,personal: List<PersonalWord>,memory: TypingMemory,language: String,previous: String?,blocked: Boolean=true,checkActive: ()->Unit={}): WordAdvice {
        val original=base.advise(raw,personal,blocked,checkActive)
        val folded=TypingMemory.fold(raw)
        val learned=memory.words.filter {it.language==language && (it.count>=2 || it.word in frequencies)}
        val counts=learned.associate {it.word to it.count}
        val context=memory.pairs.filter {it.language==language && it.previous==previous && it.count>=2}.associate {it.word to it.count}
        checkActive()
        val choices=(personal.filter {raw.isNotEmpty() && TypingMemory.fold(it.word).startsWith(folded)}.map {it.word}+
            learned.filter {raw.isEmpty() || TypingMemory.fold(it.word).startsWith(folded)}.map {it.word}+
            original.words+completions[folded].orEmpty()+if(raw.isEmpty())context.keys else emptySet())
            .filter {(!blocked || !WordSuggestions.offensive(it)) && !it.equals(raw,true)}.distinctBy {it.lowercase(Locale.ROOT)}
        val ranked=choices.sortedByDescending {
            val lower=it.lowercase(Locale.ROOT)
            (frequencies[lower] ?: 0f)+(counts[lower]?.let {n-> kotlin.math.ln(1f+n)*3f} ?: 0f)+
                (context[lower]?.let {n-> 6f+kotlin.math.ln(1f+n)*3f} ?: 0f)+
                (if(raw.isNotEmpty() && it.startsWith(raw,true))2f else 0f)+
                (if(personal.any {p->p.word.equals(it,true)})5f else 0f)
        }
        val result=(if(raw.isEmpty())ranked.take(3) else listOf(raw)+ranked.take(2)).map {WordSuggestions.preserveCase(raw,it)}.distinctBy {it.lowercase(Locale.ROOT)}
        return original.copy(words=result,misspelled=original.misspelled && raw.lowercase(Locale.ROOT) !in counts)
    }
}
