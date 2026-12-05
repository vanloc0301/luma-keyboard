package dev.luma.keyboard.engine

import dev.luma.keyboard.ibbkey.EmailCompletion

/** A word or continuation assigned to a physical QWERTY key. */
data class FlickWord(
    val key: Char,val word: String,val alternatives: List<String> = emptyList(),
    val email: EmailCompletion?=null,val emphasized: Boolean=false
) {
    companion object {
        fun glideAlternatives(active: String, ranked: List<String>): List<FlickWord> {
            val confirmed=TypingMemory.fold(active)
            val occupied=mutableSetOf<Char>()
            return ranked.filterNot { it==active }.mapNotNull { alternative ->
                val folded=TypingMemory.fold(alternative)
                val different=folded.indices.firstOrNull { folded[it]!=confirmed.getOrNull(it) }
                val keys=listOfNotNull(different?.let(folded::get),folded.lastOrNull(),folded.firstOrNull())
                keys.firstOrNull { it in 'a'..'z' && occupied.add(it) }?.let { FlickWord(it,alternative) }
            }
        }

        fun place(
            raw: String, folded: String, ranked: List<String>,
            contextual: Set<String> = emptySet(), reservedKey: Char? = null
        ): List<FlickWord> {
            val occupied=listOfNotNull(reservedKey).toMutableSet()
            return ranked.asSequence().filter { it.split(' ').all(PredictionContext::isWord) }.mapNotNull { word ->
                val spelling = TypingMemory.fold(word.substringBefore(' '))
                val preferred = when {
                    folded.isNotEmpty() && spelling.startsWith(folded) && spelling.length>folded.length ->
                        spelling.drop(folded.length)
                    spelling==folded && ' ' in word -> TypingMemory.fold(word.substringAfter(' ')).take(1)
                    else -> spelling.take(1)
                }
                // A second plausible word can use its next letter if the first already has a suggestion.
                val keys=if(word in contextual)preferred+spelling+
                    TypingMemory.fold(word.substringAfter(' ',"")).take(1) else preferred
                val key=keys.firstOrNull { it in 'a'..'z' && occupied.add(it) }
                if (key == null) null
                else FlickWord(key, WordSuggestions.preserveCase(raw, word))
            }.take(6).toList().map { choice ->
                val spelling=TypingMemory.fold(choice.word)
                if(folded.isEmpty() || ' ' in choice.word)choice
                else choice.copy(alternatives=ranked.asSequence()
                    .filter { !it.equals(choice.word,true) && TypingMemory.fold(it)==spelling }
                    .map { WordSuggestions.preserveCase(raw,it) }.distinct().take(7).toList())
            }
        }
    }
}
