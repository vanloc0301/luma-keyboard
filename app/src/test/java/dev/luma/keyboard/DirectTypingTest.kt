package dev.luma.keyboard

import android.app.Activity
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import dev.luma.keyboard.engine.*
import dev.luma.keyboard.ime.AndroidEditorPort
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Laban-style typing: words are committed directly (no composing underline) and rewritten in place. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class DirectTypingTest {
    private class DirectPort(var accept: Boolean=true) : EditorPort {
        var text=""; var composing=""; var cursor=0; var composeCalls=0; var rewrites=0
        override fun commit(text: String): Boolean { this.text=this.text.substring(0,cursor)+text+this.text.substring(cursor); cursor+=text.length; return true }
        override fun compose(text: String): Boolean { composeCalls++; composing=text; return true }
        override fun finish() { if(composing.isNotEmpty()) { val old=composing; composing=""; commit(old) } }
        override fun beforeCursor(max: Int)=text.take(cursor).takeLast(max)
        override fun deletePrevious() { if(cursor>0) { text=text.removeRange(cursor-1,cursor); cursor-- } }
        override fun moveCursor(direction: Int) { cursor=(cursor+direction).coerceIn(0,text.length) }
        override fun enter() { commit("\n") }
        override fun capsMode()=false
        override fun replaceBefore(expected: String,replacement: String): Boolean {
            if(!text.take(cursor).endsWith(expected))return false
            text=text.removeRange(cursor-expected.length,cursor); cursor-=expected.length; commit(replacement); return true
        }
        override fun rewriteBefore(expected: String,replacement: String): Boolean {
            if(!accept || !text.take(cursor).endsWith(expected))return false
            rewrites++; text=text.removeRange(cursor-expected.length,cursor); cursor-=expected.length; commit(replacement); return true
        }
    }
    private fun session(port: EditorPort,language: InputLanguage=InputLanguage.TELEX)=InputSession(port).apply { autoCap=false;directWrite=true;reset(EditorPolicy(1));this.language=language }
    /** "<" = delete key. */
    private fun InputSession.play(keys: String) = keys.forEach { if(it=='<')delete() else type(it.toString()) }

    @Test fun telexWritesDirectlyWithoutComposing() {
        val p=DirectPort(); val s=session(p)
        "tieengs Vieetj".forEach { s.type(it.toString()) }
        assertEquals("tiếng Việt",p.text); assertTrue(s.directWord); assertEquals("Việt",s.compositionText)
        s.type(" "); assertEquals("tiếng Việt ",p.text); assertEquals(0,p.composeCalls); assertFalse(s.directWord)
    }
    @Test fun directModeMatchesComposingModeForTelexAndVni() {
        val telex=listOf("tieengs vieetj ","hoaf binhf ","dduwowcj ","nguoiwf ","tieengs<<s ","vieetj<j ","quaa ","gias  ","Ddaay laf ","xin chaof cacs banj","uw<o ","truwowngf hojc")
        val vni=listOf("tie61ng vie65t ","ho2a bi2nh ","d9u7o7c5 ","vie65t<5 ")
        for((language,cases) in listOf(InputLanguage.TELEX to telex,InputLanguage.VNI to vni)) for(keys in cases) {
            val composed=DirectPort(); val c=InputSession(composed).apply { autoCap=false;reset(EditorPolicy(1));this.language=language }
            c.play(keys); c.finish()
            val direct=DirectPort(); val d=session(direct,language)
            d.play(keys); d.finish()
            assertEquals("$language $keys",composed.text,direct.text); assertEquals(keys,0,direct.composeCalls)
        }
    }
    @Test fun deleteRewritesTailAndCanEmptyTheWord() {
        val p=DirectPort(); val s=session(p)
        p.commit("a "); "tieengs".forEach { s.type(it.toString()) }
        s.delete(); assertEquals("a tiêng",p.text)
        repeat(6) { s.delete() } // raw keys t-i-e-e-n-g remain after "s"; assertEquals("a ",p.text); assertEquals("",s.compositionText); assertFalse(s.directWord)
        s.delete(); assertEquals("a",p.text)
    }
    @Test fun reopeningCommittedWordFixesMarkInPlace() {
        val p=DirectPort(); val s=session(p)
        "tieengs ".forEach { s.type(it.toString()) }
        s.delete(); s.type("f"); assertEquals("tiềng",p.text); assertEquals(0,p.composeCalls)
    }
    @Test fun cursorMovedMidWordIsDetectedAndOldTextIsNeverRewritten() {
        val p=DirectPort(); val s=session(p)
        "vie".forEach { s.type(it.toString()) }
        assertTrue(s.directIntact(3,3))
        p.cursor=0 // user tapped at the start; the selection update may arrive late
        assertFalse(s.directIntact(0,0)); assertFalse(s.directIntact(3,4))
        s.type("e"); s.finish()
        assertEquals("evie",p.text) // falls back to a fresh composing word at the new cursor
        assertTrue(p.composeCalls>0)
    }
    @Test fun selectionChangeEndsDirectWordAndNextWordStaysDirect() {
        val p=DirectPort(); val s=session(p)
        "vie".forEach { s.type(it.toString()) }; s.selectionChanged()
        assertFalse(s.directWord); s.type(" ")
        "vieetj".forEach { s.type(it.toString()) }
        assertEquals("vie việt",p.text); assertEquals(0,p.composeCalls)
    }
    @Test fun editorThatRefusesDirectRewriteFallsBackToComposing() {
        val p=DirectPort(accept=false); val s=session(p)
        "tieengs vieetj ".forEach { s.type(it.toString()) }
        assertEquals("tiếng việt ",p.text); assertTrue(p.composeCalls>0); assertEquals(0,p.rewrites)
        val legacy=InputSessionPortOnly(); val l=InputSession(legacy).apply { autoCap=false;directWrite=true;reset(EditorPolicy(1)) }
        "tieengs ".forEach { l.type(it.toString()) }; assertEquals("tiếng ",legacy.text)
    }
    @Test fun restrictedEditorsAndCjkNeverWriteDirectly() {
        for(type in listOf(0x21,0x81)) { // URLs and raw fields have dedicated tests.
            val p=DirectPort(); val s=InputSession(p).apply { autoCap=false;directWrite=true;reset(EditorPolicy(type)) }
            "tieengs".forEach { s.type(it.toString()) }; s.finish()
            assertEquals("type $type",0,p.rewrites); assertFalse(s.directWord)
        }
        val p=DirectPort(); val s=session(p)
        s.offerWord("你好"); assertFalse(s.directWord); assertEquals("你好",p.composing)
    }
    @Test fun suggestionPickGlideAndCorrectionUndoStayDirect() {
        val p=DirectPort(); val s=session(p,InputLanguage.ENGLISH)
        s.composeWords=true
        "teh".forEach { s.type(it.toString()) }
        s.offerWord("the"); assertEquals("the",p.text); assertTrue(s.directWord)
        s.type(" "); s.rememberCorrection("teh","the"); s.delete(); assertEquals("teh",p.text)
        s.type(" "); s.offerWord("hello",startDirect=true); assertEquals("teh hello",p.text)
        s.delete(); assertEquals("teh ",p.text); assertEquals(0,p.composeCalls)
    }
    @Test fun flickSuggestionReplacesDirectPrefixOnlyWhileItMatchesTheEditor() {
        val port=DirectPort();val typing=session(port)
        typing.play("dduow")
        assertTrue(typing.acceptSuggestion("đường về nhà"))
        assertEquals("đường về nhà ",port.text)
        assertFalse(typing.directWord)
        typing.play("dduow")
        port.cursor=0
        assertFalse(typing.acceptSuggestion("đường"))
        assertEquals("đường về nhà đươ",port.text)
    }
    @Test fun disabledOptionKeepsLegacyComposing() {
        val p=DirectPort(); val s=session(p); s.directWrite=false
        "tieengs".forEach { s.type(it.toString()) }
        assertEquals("",p.text); assertEquals("tiếng",p.composing)
    }

    /** Port without rewriteBefore support (default false), e.g. an older adapter. */
    private class InputSessionPortOnly : EditorPort {
        var text=""; var composing=""
        override fun commit(text: String): Boolean { this.text+=text; return true }
        override fun compose(text: String): Boolean { composing=text; return true }
        override fun finish() { text+=composing; composing="" }
        override fun beforeCursor(max: Int)=text.takeLast(max)
        override fun deletePrevious() { text=text.dropLast(1) }
        override fun moveCursor(direction: Int) {}
        override fun enter() {}
        override fun capsMode()=false
    }

    private fun runWithEditor(type: Int=1,test: (EditText,InputSession)->Unit) {
        val controller=Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity=controller.get()
            val edit=EditText(activity).apply { inputType=type }
            activity.setContentView(edit); edit.requestFocus()
            val info=EditorInfo(); val connection=edit.onCreateInputConnection(info)
            val port=AndroidEditorPort({connection},{info},{},{connection?.commitText(it.toString(),1)})
            test(edit,InputSession(port).apply { autoCap=false;directWrite=true;reset(EditorPolicy(type)) })
        } finally { controller.pause().stop().destroy() }
    }
    @Test fun realEditTextHasNoComposingSpanWhileTyping() = runWithEditor { edit,s ->
        "tieengs Vieetj".forEach { s.type(it.toString()) }
        assertEquals("tiếng Việt",edit.text.toString())
        assertEquals(-1,BaseInputConnection.getComposingSpanStart(edit.text))
        assertTrue(s.directIntact(edit.selectionStart,edit.selectionEnd))
        s.delete(); s.type("j"); s.type(" ")
        assertEquals("tiếng Việt ",edit.text.toString()); assertEquals(-1,BaseInputConnection.getComposingSpanStart(edit.text))
        s.delete(); s.type("s"); assertEquals("tiếng Viết",edit.text.toString())
    }
    @Test fun realEditTextCursorMoveStopsRewriting() = runWithEditor { edit,s ->
        "vieet".forEach { s.type(it.toString()) }
        edit.setSelection(1)
        assertFalse(s.directIntact(edit.selectionStart,edit.selectionEnd))
        s.type("j"); s.finish()
        assertEquals("vjiêt",edit.text.toString()) // new letter at the new cursor; "viêt" is never rewritten
    }
}
