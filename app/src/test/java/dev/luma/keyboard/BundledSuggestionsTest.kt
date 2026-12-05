package dev.luma.keyboard

import dev.luma.keyboard.engine.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class BundledSuggestionsTest {
    @Test fun actualBundledEnglishDictionaryCorrectsCommonTypoWithoutDuplicatingComposition() {
        val words=RuntimeEnvironment.getApplication().assets.open("glide/en.tsv").bufferedReader().useLines { lines -> lines.take(20000).mapNotNull { line -> val p=line.split('\t');p.getOrNull(1)?.toFloatOrNull()?.let { LexiconWord(p[0],it) } }.toList() }
        val engine=WordSuggestions(words)
        assertEquals("Hello",engine.advise("Helo",emptyList()).correction)
        assertFalse(engine.advise("hello",emptyList()).misspelled)
        assertTrue(engine.advise("hel",emptyList()).words.any { it.startsWith("hel") && it.length>3 })
    }
    @Test fun vietnameseContextRanksExpectedWordsAndUsesOneWordPerPhysicalKey() {
        val assets=RuntimeEnvironment.getApplication().assets
        val words=assets.open("glide/vi.tsv").bufferedReader().useLines { lines ->
            lines.take(20000).map { it.split('\t') }.map { LexiconWord(it[0],it[1].toFloat()) }.toList()
        }
        val contexts=assets.open("glide/vi-next.tsv").bufferedReader().useLines { lines ->
            val rows=lines.filter { it.isNotBlank() && !it.startsWith('#') }.map { it.split('\t') }.toList()
            assertEquals(rows.size,rows.distinctBy { it[0] }.size)
            rows.associate { it.first() to it.drop(1) }
        }
        val advisor=ContextSuggestions(words)
        val memory=TypingMemory()
        for((previous,expected) in listOf(
            "cảm" to "ơn","hẹn" to "gặp","chúc" to "mừng","bây" to "giờ",
            "hôm" to "nay","ăn" to "cơm","ngủ" to "ngon","buổi" to "sáng",
            "điện" to "thoại","nhắn" to "tin","chờ" to "một","thời" to "gian"
        )) {
            val advice=advisor.advise("",emptyList(),memory,"vi",previous,nextWords=contexts.getValue(previous))
            assertTrue("$previous → $expected in ${advice.words}",expected in advice.words)
            assertTrue("$previous → $expected in ${advice.flickWords}",advice.flickWords.any { it.word==expected })
            assertEquals(advice.flickWords.size,advice.flickWords.distinctBy { it.key }.size)
        }
        val accented=advisor.advise("G",emptyList(),memory,"vi","hẹn",nextWords=contexts.getValue("hẹn"))
        assertTrue(FlickWord('a',"Gặp") in accented.flickWords)
        assertTrue(advisor.advise("",emptyList(),memory,"vi",null).flickWords.isEmpty())
    }
}
