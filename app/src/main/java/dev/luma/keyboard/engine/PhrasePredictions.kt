package dev.luma.keyboard.engine

import java.text.Normalizer
import java.util.Locale

/** Forecasts a short continuation using only context in the current sentence. */
object PredictionContext {
    private const val word="[\\p{L}\\p{M}]+(?:'[\\p{L}\\p{M}]+)?"
    private val token=Regex(word)
    private val whitespace=Regex("[ \\t]+")
    private val suffix=Regex("(?:^|[^\\p{L}\\p{M}\\p{N}_@'])((?:$word[ \\t]+){1,3})\\z")

    fun priorWords(prefix: String): List<String> {
        val normalized=Normalizer.normalize(prefix,Normalizer.Form.NFC).lowercase(Locale.ROOT).replace('’','\'')
        return suffix.find(normalized)?.groupValues?.get(1)?.trim()?.split(whitespace).orEmpty()
    }

    fun isWord(text: String)=token.matches(text)
}

class PhrasePredictions(private val templates: Map<String,List<String>>) {
    fun suggest(raw: String, prior: List<String>, memory: TypingMemory, language: String, blockOffensive: Boolean): String? {
        if(prior.isEmpty())return null
        val folded=TypingMemory.fold(raw)
        val accented=folded!=raw.lowercase(Locale.ROOT)
        fun matches(text: String): Boolean {
            val first=text.substringBefore(' ')
            return if(accented)first.startsWith(raw,true) else TypingMemory.fold(first).startsWith(folded)
        }
        val fallback=(prior.size downTo 1).firstNotNullOfOrNull { size ->
            templates[prior.takeLast(size).joinToString(" ")].orEmpty().asSequence()
                .filter { matches(it) }
                .filter { text ->
                    val tokens=text.split(' ')
                    tokens.size in 2..(if(size==1)2 else 5) && (!blockOffensive || tokens.none(WordSuggestions::offensive))
                }.minByOrNull { text -> text.count { it==' ' } }
        }

        // Extend beyond two words only when the incoming and outgoing pairs repeatedly agree.
        val transitions=memory.pairs.asSequence().filter { it.language==language && it.count>=2 }.groupBy(LearnedPair::previous)
        val previous=prior.getOrNull(prior.lastIndex-1)
        val incomingCount=transitions[previous].orEmpty().firstOrNull { it.word==prior.last() }?.count ?: 0
        val tail=mutableListOf<String>()
        var current=prior.last()
        var weakest=Int.MAX_VALUE
        while(tail.size<5) {
            val minimum=when(tail.size) { 0,1 -> if(incomingCount>=2)2 else 4; 2,3 -> 3; else -> 4 }
            if(tail.size>=2 && (incomingCount<minimum || weakest<minimum))break
            val ranked=transitions[current].orEmpty().asSequence()
                .filter { it.word!=prior.last() && it.word !in tail && (tail.isNotEmpty() || matches(it.word)) }
                .filter { !blockOffensive || !WordSuggestions.offensive(it.word) }
                .sortedByDescending(LearnedPair::count).take(2).toList()
            val best=ranked.firstOrNull() ?: break
            if(best.count<minimum || (ranked.size==2 && best.count*2<ranked[1].count*(if(tail.size<2)3 else 4)))break
            tail.add(best.word)
            current=best.word
            weakest=minOf(weakest,best.count)
        }
        return if(tail.size>=2)tail.joinToString(" ") else fallback
    }
}
