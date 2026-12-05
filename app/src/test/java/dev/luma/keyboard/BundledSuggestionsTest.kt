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
    @Test fun vietnameseCorrectionUsesContextAndProtectsKnownAndLearnedWords() {
        val assets=RuntimeEnvironment.getApplication().assets
        val words=assets.open("glide/vi.tsv").bufferedReader().useLines { lines ->
            lines.take(20000).map { it.split('\t') }.map { LexiconWord(it[0],it[1].toFloat()) }.toList()
        }
        val model=FlickPredictionEngine(words,mapOf("tôi" to listOf("không","đang")),PhrasePredictions(emptyMap()))
        val empty=TypingMemory()
        assertEquals("không",model.correctVietnamese("khogn",listOf("tôi"),emptyList(),empty,true))
        assertNull(model.correctVietnamese("bạn",listOf("tôi"),emptyList(),empty,true))
        assertNull(model.correctVietnamese("KHOGN",listOf("tôi"),emptyList(),empty,true))
        val learned=(1..3).fold(empty) { memory,_ -> memory.record("vi","minok","hẹn") }
        assertEquals("minok",model.correctVietnamese("minko",listOf("hẹn"),emptyList(),learned,true))
        assertNull(model.correctVietnamese("minok",listOf("hẹn"),emptyList(),learned,true))
        assertNull(model.correctVietnamese("minko",listOf("hẹn"),emptyList(),empty,true))
        val ambiguous=FlickPredictionEngine(listOf(LexiconWord("bạn",7f),LexiconWord("bàn",7f)),emptyMap(),PhrasePredictions(emptyMap()))
        assertNull(ambiguous.correctVietnamese("ban",emptyList(),emptyList(),empty,true))
    }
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
        val advisor=FlickPredictionEngine(words,contexts,PhrasePredictions(emptyMap()))
        val memory=TypingMemory()
        for((previous,expected) in listOf(
            "cảm" to "ơn","hẹn" to "gặp","chúc" to "mừng","bây" to "giờ",
            "hôm" to "nay","ăn" to "cơm","ngủ" to "ngon","buổi" to "sáng",
            "điện" to "thoại","nhắn" to "tin","chờ" to "một","thời" to "gian"
        )) {
            val advice=advisor.predict("",listOf(previous),emptyList(),memory,"vi",true)
            assertTrue("$previous → $expected in $advice",advice.any { it.word==expected })
            assertEquals(advice.size,advice.distinctBy { it.key }.size)
        }
        val accented=advisor.predict("G",listOf("hẹn"),emptyList(),memory,"vi",true)
        assertTrue(FlickWord('a',"Gặp") in accented)
        val competing=advisor.predict("",listOf("hẹn"),emptyList(),memory,"vi",true)
        assertEquals('g',competing.first {it.word=="gặp"}.key)
        assertNotEquals('g',competing.first {it.word=="giờ"}.key)
        val withCycle=advisor.predict("",listOf("hẹn"),emptyList(),memory,"vi",true,reservedKey='g')
        assertTrue(withCycle.any {it.word=="gặp" && it.key!='g'})
        for((prefix,expected) in listOf("" to "việc","v" to "việc","vi" to "việc","g" to "gì")) {
            val results=advisor.predict(prefix,listOf("tôi","đang","làm"),emptyList(),memory,"vi",true)
            assertEquals(prefix,expected,results.first().word)
        }
        assertTrue(advisor.predict("",emptyList(),emptyList(),memory,"vi",true).isNotEmpty())
        for((prefix,expected) in listOf("đang làm " to "gì","làm việc " to "ở","sẽ gửi " to "cho","cảm ơn " to "bạn")) {
            val prior=PredictionContext.priorWords(prefix)
            val advice=advisor.predict("",prior,emptyList(),memory,"vi",true)
            assertEquals(prefix,expected,advice.first().word)
        }
        val personal=memory.record("vi","quán","hẹn").record("vi","quán","hẹn").record("vi","quán","hẹn")
        assertEquals("quán",advisor.predict("qu",listOf("hẹn"),emptyList(),personal,"vi",true).first().word)
        assertEquals(listOf("tôi","đang","làm"),PredictionContext.priorWords("Tôi ĐANG la\u0300m "))
        assertEquals(listOf("làm"),PredictionContext.priorWords("đang\nlàm "))
        assertTrue(PredictionContext.priorWords("đang làm. ").isEmpty())
        assertTrue(PredictionContext.priorWords("đang làm \n").isEmpty())
        assertEquals(listOf("i","don't","know"),PredictionContext.priorWords("But I don’t know "))
    }
    @Test fun phrasePredictionsUseBilingualContextAndLearnConsecutiveTransitions() {
        val assets=RuntimeEnvironment.getApplication().assets
        fun engine(tag: String): PhrasePredictions {
            val table=assets.open("glide/$tag-phrases.tsv").bufferedReader().useLines { lines ->
                lines.filter { it.isNotBlank() && !it.startsWith('#') }.associate { line ->
                    val parts=line.split('\t');parts.first() to parts.drop(1)
                }
            }
            return PhrasePredictions(table)
        }
        val vi=engine("vi")
        val en=engine("en")
        val empty=TypingMemory()
        val vietnamese=listOf("mình","đang","trên")
        val english=listOf("i","will","be")
        assertEquals("đường về nhà",vi.suggest("du",vietnamese,empty,"vi",true))
        assertNull(vi.suggest("dú",vietnamese,empty,"vi",true))
        assertEquals("back in a minute",en.suggest("b",english,empty,"en",true))
        assertNull(en.suggest("",listOf("i"),empty,"en",true))
        assertEquals("ngủ ngon",vi.suggest("n",listOf("chúc"),empty,"vi",true))
        assertEquals("tomorrow morning",en.suggest("",listOf("see","you"),empty,"en",true))
        var memory=empty
        repeat(3) {
            memory=memory.record("vi","trên","đang").record("vi","đường","trên")
                .record("vi","qua","đường").record("vi","chợ","qua")
        }
        assertEquals("đường qua chợ",vi.suggest("d",vietnamese,memory,"vi",true))
        assertEquals("đường về nhà",vi.suggest("d",vietnamese,memory,"en",true))
        // Equally frequent conflicting personal continuations back off to the bundled phrase.
        repeat(3) { memory=memory.record("vi","về","đường") }
        assertEquals("đường về nhà",vi.suggest("d",vietnamese,memory,"vi",true))
        assertEquals(listOf(FlickWord('u',"đường về nhà")),FlickWord.place("d","d",listOf("đường về nhà")))
        assertEquals(listOf(FlickWord('n',"ngủ ngon")),FlickWord.place("ngủ","ngu",listOf("ngủ ngon")))
        assertEquals(listOf(FlickWord('e',"the"),FlickWord('r',"there")),FlickWord.place("th","th",listOf("the","there")))
        assertEquals(listOf("help","he'll"),FlickWord.glideAlternatives("hello",listOf("hello","help","he'll")).map(FlickWord::word))
    }

    @Test fun longLearnedContinuationsRequireRepeatedEvidenceOnEveryPair() {
        val engine=PhrasePredictions(emptyMap())
        val prior=listOf("chúng","ta")
        val chain=listOf("chúng","ta","sẽ","gặp","lại","vào","mai","nhé")
        var memory=TypingMemory()
        fun repeatChain() {
            for((previous,word) in chain.zipWithNext())memory=memory.record("vi",word,previous)
        }
        repeat(2) { repeatChain() }
        assertEquals("sẽ gặp",engine.suggest("",prior,memory,"vi",true))
        repeatChain()
        assertEquals("sẽ gặp lại vào",engine.suggest("",prior,memory,"vi",true))
        repeatChain()
        assertEquals("sẽ gặp lại vào mai",engine.suggest("",prior,memory,"vi",true))
        assertNull(engine.suggest("",prior,memory,"en",true))
    }

    @Test fun exactManualVietnameseSpellingRanksAheadAndKeepsOtherTones() {
        val model=FlickPredictionEngine(listOf(
            LexiconWord("xã",6f),LexiconWord("xa",5.5f),LexiconWord("xạ",4f),
            LexiconWord("xà",3f),LexiconWord("xá",2f)
        ),emptyMap(),PhrasePredictions(emptyMap()))
        fun onX(memory: TypingMemory)=model.predict("xa",emptyList(),emptyList(),memory,"vi",true).first {it.key=='x'}
        assertEquals("xã",onX(TypingMemory()).word)
        val learned=onX(TypingMemory().record("vi","xa",null))
        assertEquals("xa",learned.word)
        assertEquals(setOf("xã","xạ","xà","xá"),learned.alternatives.toSet())
    }

    @Test fun typedPairsCanContinueAfterOneOrTwoRepetitions() {
        val phrase=PhrasePredictions(emptyMap())
        val chain=listOf("trưa","mình","ghé","quán","bánh","cuốn")
        var memory=TypingMemory()
        for((previous,word) in chain.zipWithNext())memory=memory.record("vi",word,previous)
        assertEquals("ghé quán",phrase.suggest("gh",listOf("trưa","mình"),memory,"vi",true))
        for((previous,word) in chain.zipWithNext())memory=memory.record("vi",word,previous)
        assertEquals("ghé quán bánh cuốn",phrase.suggest("gh",listOf("trưa","mình"),memory,"vi",true))
        assertEquals("ghé quán",phrase.suggest("gh",emptyList(),memory,"vi",true))
    }

    @Test fun learnedContextOutranksCommonWordsAndAvoidsRepeatingTheLastWord() {
        val phrases=PhrasePredictions(emptyMap())
        val model=FlickPredictionEngine(listOf(LexiconWord("và",8f),LexiconWord("có",8f),LexiconWord("đi",5f)),
            mapOf("và" to listOf("và","có","đi")),phrases)
        var memory=TypingMemory()
        repeat(3) {
            val sentence=listOf("trưa","mình","và","lan","ghé","quán","cũ")
            sentence.forEachIndexed {index,word->
                val context=sentence.take(index).takeLast(3)
                memory=memory.record("vi",word,context.lastOrNull(),context=context)
            }
        }
        val after=listOf("trưa","mình","và")
        val results=model.predict("",after,emptyList(),memory,"vi",true)
        assertEquals("lan ghé quán cũ",results.first().word)
        assertFalse(results.any {it.word=="và"})
        assertEquals("lan ghé quán cũ",phrases.suggest("",after,memory,"vi",true))
    }
}
