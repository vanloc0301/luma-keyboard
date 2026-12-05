package dev.luma.keyboard.engine

/** A full suggestion assigned to a physical Vietnamese QWERTY key. */
data class FlickWord(val key: Char, val word: String) {
    companion object {
        fun place(raw: String, folded: String, ranked: List<String>): List<FlickWord> {
            val occupied = mutableSetOf<Char>()
            return ranked.asSequence().filter { it.all(Char::isLetter) }.mapNotNull { word ->
                val spelling = TypingMemory.fold(word)
                val index = if (spelling.startsWith(folded) && spelling.length > folded.length) folded.length else 0
                val key = spelling.getOrNull(index)
                if (key == null || key !in 'a'..'z' || !occupied.add(key)) null
                else FlickWord(key, WordSuggestions.preserveCase(raw, word))
            }.take(6).toList()
        }
    }
}
