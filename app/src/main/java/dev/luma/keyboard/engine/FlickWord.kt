package dev.luma.keyboard.engine

/** A word or continuation assigned to a physical QWERTY key. */
data class FlickWord(val key: Char, val word: String) {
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

        fun place(raw: String, folded: String, ranked: List<String>): List<FlickWord> {
            val occupied = mutableSetOf<Char>()
            return ranked.asSequence().filter { it.split(' ').all(PredictionContext::isWord) }.mapNotNull { word ->
                val spelling = TypingMemory.fold(word.substringBefore(' '))
                val key = when {
                    folded.isNotEmpty() && spelling.startsWith(folded) && spelling.length>folded.length ->
                        spelling.asSequence().drop(folded.length).firstOrNull { it in 'a'..'z' && it !in occupied }
                    spelling==folded && ' ' in word -> TypingMemory.fold(word.substringAfter(' ')).firstOrNull()
                    else -> spelling.firstOrNull()
                }
                if (key == null || key !in 'a'..'z' || !occupied.add(key)) null
                else FlickWord(key, WordSuggestions.preserveCase(raw, word))
            }.take(6).toList()
        }
    }
}
