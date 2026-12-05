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
        val folded=TypingMemory.fold(raw)
        if(prior.isEmpty() && folded.length<2)return null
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

        val transitions=memory.pairs.asSequence().filter { it.language==language }.groupBy(LearnedPair::previous)
        val learned=memory.transitions.asSequence().filter {it.language==language}.groupBy(LearnedTransition::context)
        fun bestAfter(context: List<String>,first: Boolean): String? {
            for(depth in minOf(context.size,3) downTo 2) {
                val recorded=learned[TypingMemory.contextKey(context.takeLast(depth))].orEmpty()
                    .filter {it.word!=context.last() && it.count>=2 && (!first || matches(it.word))}
                    .filter { !blockOffensive || !WordSuggestions.offensive(it.word) }
                    .sortedByDescending(LearnedTransition::count)
                val best=recorded.firstOrNull() ?: continue
                if(recorded.getOrNull(1)?.count==best.count)return null
                return best.word
            }
            return null
        }
        if(learned.isNotEmpty()) {
            val seed=if(prior.isEmpty())transitions.values.asSequence().flatten()
                .filter {it.count>=2 && matches(it.previous) && it.word!=it.previous}
                .filter { !blockOffensive || listOf(it.previous,it.word).none(WordSuggestions::offensive) }
                .maxByOrNull(LearnedPair::count)?.let {listOf(it.previous,it.word)}.orEmpty()
            else emptyList()
            val tail=seed.toMutableList()
            while(tail.size<5) {
                val next=bestAfter(prior+tail,tail.isEmpty()) ?: break
                if(next in tail)break
                tail.add(next)
            }
            if(tail.size>=2)return tail.joinToString(" ")
        }
        if(prior.isEmpty()) {
            return transitions.asSequence().filter { matches(it.key) }.flatMap { (_,pairs)->pairs.asSequence() }
                .filter {it.count>=2 && (!blockOffensive || listOf(it.previous,it.word).none(WordSuggestions::offensive))}
                .maxByOrNull(LearnedPair::count)?.let { "${it.previous} ${it.word}" }
        }
        val previous=prior.getOrNull(prior.lastIndex-1)
        val incomingCount=transitions[previous].orEmpty().firstOrNull { it.word==prior.last() }?.count ?: 0
        val tail=mutableListOf<String>()
        var current=prior.last()
        var weakest=Int.MAX_VALUE
        while(tail.size<5) {
            val minimum=when(tail.size) {
                0,1 -> if(incomingCount>=1 && folded.isNotEmpty())1 else if(incomingCount>=2)2 else 4
                2,3 -> if(folded.isNotEmpty())2 else 3
                else -> if(folded.isNotEmpty())3 else 4
            }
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
