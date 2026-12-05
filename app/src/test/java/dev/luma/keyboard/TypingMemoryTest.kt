package dev.luma.keyboard

import dev.luma.keyboard.engine.*
import dev.luma.keyboard.ibbkey.EmailCompletions
import dev.luma.keyboard.ibbkey.LearnedEmail
import dev.luma.keyboard.settings.LearningStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TypingMemoryTest {
    @Test fun emailDomainOffersAppendTheMissingPartAndKnownAddressesAreBold() {
        val candidates=EmailCompletions.suggest("locha9066@",emptyList(),false)
        assertEquals("@gmail.com",candidates.first {it.key=='g'}.word)
        assertEquals("@outlook.com",candidates.first {it.key=='o'}.word)
        val gmail=EmailCompletions.suggest("locha9066@gm",emptyList(),true).first()
        assertEquals("ail.com",gmail.email?.suffix)
        val address="locha9066@gmail.com"
        val one=EmailCompletions.suggest("loch",listOf(LearnedEmail(address,1)),false)
        assertTrue(one.isEmpty())
        val repeated=EmailCompletions.suggest("loch",listOf(LearnedEmail(address,2)),false).single()
        assertEquals(address,repeated.word)
        assertTrue(repeated.emphasized)
        assertEquals("a9066@gmail.com",repeated.email?.suffix)
        assertFalse(EmailCompletions.allowed(EditorPolicy(0x21,0x1000000)))
        assertFalse(EmailCompletions.allowed(EditorPolicy(0x81)))
        assertFalse(EmailCompletions.allowed(EditorPolicy(0x11)))
    }
    @Test fun modelNormalizesFiltersAndBounds() {
        var memory=TypingMemory()
        listOf("abc123","a@b.com","https://abc.vn","hai từ","x","địt").forEach {memory=memory.record("vi",it,"xin")}
        assertTrue(memory.words.isEmpty());assertTrue(memory.pairs.isEmpty())
        memory=memory.record("vi","CHÀO","Xin").record("vi","chào","xin").record("en","chào",null)
        assertEquals(2,memory.words.first().count);assertEquals("chào",memory.words.first().word)
        assertEquals("xin",memory.pairs.single().previous);assertEquals(2,memory.pairs.single().count)
        repeat(1200){memory=memory.record("vi","chào","xin")};assertEquals(1000,memory.words.first().count)
    }
    @Test fun privacyPolicyAndUndoContext() {
        listOf(EditorPolicy(0x81),EditorPolicy(0x80001),EditorPolicy(0x21),EditorPolicy(0x11),EditorPolicy(1,0x1000000),EditorPolicy(2)).forEach {
            assertFalse(TypingMemory.allowed(true,it,InputLanguage.TELEX))
        }
        assertFalse(TypingMemory.allowed(false,EditorPolicy(1),InputLanguage.TELEX))
        assertTrue(TypingMemory.allowed(true,EditorPolicy(1),InputLanguage.TELEX))
        val context=LearningContext();context.boundary("chào");context.reset();assertNull(context.confirmPending())
        context.boundary("xin");assertEquals("xin",context.confirmPending()?.word)
        context.boundary("chào");assertEquals(listOf("xin"),context.confirmPending()?.context)
    }
    @Test fun accentCompletionLocalRankingAndLanguageIsolation() {
        val advisor=ContextSuggestions(listOf(LexiconWord("chào",6f),LexiconWord("cháu",5f),LexiconWord("châu",4f),LexiconWord("bạn",6f),LexiconWord("mai",3f)))
        val empty=TypingMemory()
        assertTrue("chào" in advisor.advise("cha",emptyList(),empty,"vi",null).words)
        var memory=empty.record("vi","lumara",null)
        assertFalse("lumara" in advisor.advise("lum",emptyList(),memory,"vi",null).words)
        memory=memory.record("vi","lumara",null)
        assertTrue("lumara" in advisor.advise("lum",emptyList(),memory,"vi",null).words)
        assertFalse("lumara" in advisor.advise("lum",emptyList(),memory,"en",null).words)
        repeat(3){memory=memory.record("vi","mai","chào")}
        assertEquals("mai",advisor.advise("",emptyList(),memory,"vi","chào").words.first())
        val values=advisor.advise("CH",listOf(PersonalWord("1","Chào")),memory,"vi",null).words
        assertEquals(values.size,values.map {it.lowercase()}.distinct().size)
        assertEquals("CH",values.first())
    }
    @Test fun storeOptInSurvivesReloadAndClearRejectsStaleWrites()=runBlocking {
        val store=LearningStore(RuntimeEnvironment.getApplication())
        assertTrue(store.state.first().enabled)
        store.setEnabled(false);store.clear()
        var state=store.state.first();store.record("vi","chào","xin",state.epoch)
        assertTrue(store.state.first().memory.words.isEmpty())
        store.setEnabled(true);state=store.state.first();store.record("vi","chào","xin",state.epoch)
        assertEquals(1,LearningStore(RuntimeEnvironment.getApplication()).state.first().memory.words.single().count)
        store.clear();store.record("vi","chào","xin",state.epoch)
        assertTrue(store.state.first().memory.words.isEmpty())
        val current=store.state.first().epoch;store.setEnabled(false);store.record("vi","chào",null,current)
        assertTrue(store.state.first().memory.words.isEmpty())
    }
}
