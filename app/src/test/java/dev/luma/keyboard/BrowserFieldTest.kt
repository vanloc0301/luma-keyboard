package dev.luma.keyboard

import dev.luma.keyboard.engine.*
import org.junit.Assert.*
import org.junit.Test

/** Chromium's ordinary omnibox uses URL + NO_SUGGESTIONS (inputType 0x80011, imeOptions 0x12000002). */
class BrowserFieldTest {
    private class Field: EditorPort {
        var committed="";var composing=""
        val text get()=committed+composing
        override fun commit(text: String): Boolean {committed+=text;return true}
        override fun compose(text: String): Boolean {composing=text;return true}
        override fun finish(){committed+=composing;composing=""}
        override fun beforeCursor(max: Int)=text.takeLast(max)
        override fun deletePrevious(){if(composing.isNotEmpty())composing=composing.dropLast(1)else committed=committed.dropLast(1)}
        override fun moveCursor(direction: Int){}
        override fun enter(){}
        override fun capsMode()=false
        override fun rewriteBefore(expected: String,replacement: String): Boolean {
            if(!text.endsWith(expected))return false
            finish();committed=committed.dropLast(expected.length)+replacement;return true
        }
    }
    private fun typing(keys: String): String {
        val field=Field();val session=InputSession(field)
        session.reset(EditorPolicy(0x80011,0x12000002));session.autoCap=false
        keys.forEach {session.type(it.toString())};session.finish()
        return field.text
    }
    @Test fun addressBarAllowsVietnameseSearch() {
        assertTrue(EditorPolicy(0x80011,0x12000002).vietnameseInUrl);assertFalse(EditorPolicy(0x80011,0x12000002).compose)
        assertEquals("chào bạn",typing("chaof banj"))
        assertEquals("tiếng việt",typing("tieengs vieetj"))
    }
    @Test fun normalAddressBarUsesDirectTelexAndPublicSuggestionsWithoutLearning() {
        val policy=EditorPolicy(0x80011,0x12000002)
        val field=Field()
        val session=InputSession(field).apply {reset(policy);autoCap=false}
        "tieengs".forEach {session.type(it.toString())}
        assertEquals("tiếng",field.committed)
        assertEquals("",field.composing)
        assertTrue(session.directWord)
        assertTrue(dev.luma.keyboard.ibbkey.IBBKeyFeatures.allowsFlick(policy))
        assertFalse(TypingMemory.allowed(true,policy,InputLanguage.TELEX))
        assertFalse(dev.luma.keyboard.ibbkey.IBBKeyFeatures.allowsFlick(EditorPolicy(0x80011,0x13000002)))
    }
    @Test fun domainsAndPathsStayLiteral() {
        assertEquals("google.com",typing("google.com"))
        assertEquals("www.facebook.com/abc",typing("www.facebook.com/abc"))
        assertEquals("https://vnexpress.net",typing("https://vnexpress.net"))
        assertEquals("me@mail.com",typing("me@mail.com"))
    }
    @Test fun emailAndPasswordStillRaw() {
        assertFalse(EditorPolicy(0x21).compose);assertFalse(EditorPolicy(0x81).compose)
    }
    @Test fun englishWordsInAddressBarAreRestoredOnSpace() {
        assertEquals("google ",typing("google "));assertEquals("facebook ",typing("facebook "));assertEquals("youtube ",typing("youtube "))
        assertEquals("chào bạn ",typing("chaof banj "));assertEquals("người việt ",typing("nguwowif vieetj "))
    }
    @Test fun syllableCheckerAcceptsVietnameseAndRejectsForeign() {
        listOf("tiếng","việt","người","gì","quyển","nghiêng","khuya","lội","lộiii","oẳn","xoong","đường").forEach {assertTrue(it,VietnameseSpelling.valid(it))}
        listOf("gôgle","facebôk","vnẽpress","ưw","bôk","tiêngs").forEach {assertFalse(it,VietnameseSpelling.valid(it))}
    }
}
