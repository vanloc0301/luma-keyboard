package dev.luma.keyboard.engine

import java.text.Normalizer
import java.util.Locale

data class LearnedWord(val language: String,val word: String,val count: Int)
data class LearnedPair(val language: String,val previous: String,val word: String,val count: Int)

/** Bounded, immutable counts. No sentences, editor contents, application IDs or timestamps. */
data class TypingMemory(val words: List<LearnedWord> = emptyList(),val pairs: List<LearnedPair> = emptyList()) {
    fun record(language: String,word: String,previous: String?): TypingMemory {
        val clean=cleanWord(word) ?: return this
        val prior=previous?.let(::cleanWord)
        val old=words.firstOrNull {it.language==language && it.word==clean}
        val updated=(words.filterNot {it==old}+LearnedWord(language,clean,((old?.count ?: 0)+1).coerceAtMost(1000))).sortedByDescending {it.count}.take(2000)
        val nextPairs=if(prior==null)pairs else {
            val pair=pairs.firstOrNull {it.language==language && it.previous==prior && it.word==clean}
            (pairs.filterNot {it==pair}+LearnedPair(language,prior,clean,((pair?.count ?: 0)+1).coerceAtMost(1000))).sortedByDescending {it.count}.take(4000)
        }
        return TypingMemory(updated,nextPairs)
    }
    companion object {
        fun cleanWord(value: String): String? {
            val word=Normalizer.normalize(value,Normalizer.Form.NFC).lowercase(Locale.ROOT)
            return word.takeIf {it.length in 2..32 && it.all(Char::isLetter) && !WordSuggestions.offensive(it)}
        }
        fun allowed(enabled: Boolean,policy: EditorPolicy,language: InputLanguage)=enabled && policy.smartTyping && !policy.noLearning && language.glideTag!=null
        fun fold(value: String)=Normalizer.normalize(value.lowercase(Locale.ROOT).replace('đ','d'),Normalizer.Form.NFD).filter {Character.getType(it)!=Character.NON_SPACING_MARK.toInt()}
    }
}

/** Only a word followed by Space AND another typed word is confirmed. Delete/move/paste reset it. */
class LearningContext {
    var previous: String?=null;private set
    private var pending: Pair<String,String?>?=null
    fun boundary(word: String) {
        val clean=TypingMemory.cleanWord(word)
        if(clean==null){reset();return}
        pending=clean to previous;previous=clean
    }
    fun nextTypedWord(): Pair<String,String?>?=pending.also {pending=null}
    fun reset(){previous=null;pending=null}
}

/** Accent-insensitive completion and local context reranking; legacy correction remains conservative. */
class ContextSuggestions(words: List<LexiconWord>,private val base: WordSuggestions=WordSuggestions(words)) {
    private val frequencies=words.associate {it.text.lowercase(Locale.ROOT) to it.frequency}
    private val commonWords=words.sortedByDescending {it.frequency}.take(32).map {it.text}
    private val completions=buildMap<String,List<String>> {
        words.sortedByDescending {it.frequency}.forEach {word ->
            val folded=TypingMemory.fold(word.text)
            for(n in 1..minOf(24,folded.length)) {
                val prefix=folded.take(n);val old=get(prefix).orEmpty()
                if(old.size<8 && word.text !in old)put(prefix,old+word.text)
            }
        }
    }
    fun advise(raw: String,personal: List<PersonalWord>,memory: TypingMemory,language: String,previous: String?,blocked: Boolean=true,
        nextWords: List<String>?=null,checkActive: ()->Unit={}): WordAdvice {
        val original=base.advise(raw,personal,blocked,checkActive)
        val folded=TypingMemory.fold(raw)
        val learned=memory.words.filter {it.language==language && (it.count>=2 || it.word in frequencies)}
        val counts=learned.associate {it.word to it.count}
        val context=memory.pairs.filter {it.language==language && it.previous==previous && it.count>=2}.associate {it.word to it.count}
        val contextRanks=nextWords.orEmpty().filter {TypingMemory.fold(it).startsWith(folded)}
            .mapIndexed { index, word -> word to (16f-index*2f).coerceAtLeast(0f) }.toMap()
        checkActive()
        val fallback=if(raw.isEmpty() && nextWords!=null)commonWords else emptyList()
        val choices=(personal.filter {raw.isNotEmpty() && TypingMemory.fold(it.word).startsWith(folded)}.map {it.word}+
            learned.filter {raw.isEmpty() || TypingMemory.fold(it.word).startsWith(folded)}.map {it.word}+
            original.words+completions[folded].orEmpty()+contextRanks.keys+fallback+
            if(raw.isEmpty())context.keys else emptySet())
            .filter {(!blocked || !WordSuggestions.offensive(it)) && !it.equals(raw,true)}.distinctBy {it.lowercase(Locale.ROOT)}
        val ranked=choices.sortedByDescending {
            val lower=it.lowercase(Locale.ROOT)
            (frequencies[lower] ?: 0f)+(counts[lower]?.let {n-> kotlin.math.ln(1f+n)*3f} ?: 0f)+
                (context[lower]?.let {n-> (if(nextWords!=null)14f else 6f)+kotlin.math.ln(1f+n)*3f} ?: 0f)+
                (contextRanks[lower] ?: 0f)+
                (if(raw.isNotEmpty() && it.startsWith(raw,true))2f else 0f)+
                (if(personal.any {p->p.word.equals(it,true)})5f else 0f)
        }
        val result=(if(raw.isEmpty())ranked.take(3) else listOf(raw)+ranked.take(2)).map {WordSuggestions.preserveCase(raw,it)}.distinctBy {it.lowercase(Locale.ROOT)}
        return original.copy(
            words=result,
            misspelled=original.misspelled && raw.lowercase(Locale.ROOT) !in counts,
            flickWords=if(nextWords!=null)FlickWord.place(raw,folded,ranked) else emptyList()
        )
    }
}
