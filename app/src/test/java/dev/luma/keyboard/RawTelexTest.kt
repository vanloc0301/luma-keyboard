package dev.luma.keyboard

import android.app.Activity
import android.view.KeyEvent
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

/** TYPE_NULL editors (terminals, games, some web views) only take key events: Telex runs by DEL + characters. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class RawTelexTest {
    /** A terminal-like editor: no InputConnection text, only key events. */
    private class Terminal {
        val screen=StringBuilder(); var dels=0
        val port=AndroidEditorPort({null},{EditorInfo().apply { inputType=0 }},
            { key -> if(key==KeyEvent.KEYCODE_DEL && screen.isNotEmpty()) { dels++;screen.deleteCharAt(screen.length-1) } },
            { c -> screen.append(c) })
    }
    private fun session(port: EditorPort,direct: Boolean=true)=InputSession(port).apply { autoCap=false;directWrite=direct;reset(EditorPolicy(0)) }

    @Test fun telexWorksThroughKeyEventsInRawEditor() {
        val t=Terminal(); val s=session(t.port)
        "tieengs Vieetj ".forEach { s.type(it.toString()) }
        assertEquals("tiếng Việt ",t.screen.toString())
        assertEquals(0,s.compositionText.length)
    }
    @Test fun rawRewriteOnlyResendsTheChangedTail() {
        val t=Terminal(); val s=session(t.port)
        "vieet".forEach { s.type(it.toString()) }; t.dels=0
        s.type("j"); assertEquals("việt",t.screen.toString()); assertEquals(2,t.dels) // "êt" → "ệt"
    }
    @Test fun rawDeleteAndVniWork() {
        val t=Terminal(); val s=session(t.port)
        "tieengs".forEach { s.type(it.toString()) }; s.delete()
        assertEquals("tiêng",t.screen.toString())
        val v=Terminal(); val n=InputSession(v.port).apply { autoCap=false;directWrite=true;reset(EditorPolicy(0));language=InputLanguage.VNI }
        "vie65t ".forEach { n.type(it.toString()) }; assertEquals("việt ",v.screen.toString())
    }
    @Test fun rawSelectionUpdateWithoutTextKeepsTheWord() {
        val t=Terminal(); val s=session(t.port)
        "vie".forEach { s.type(it.toString()) }
        assertTrue(s.directIntact(3,3)) // nothing readable: trusted
        s.type("e"); s.type("j"); assertEquals("việ",t.screen.toString())
    }
    @Test fun rawStaysLiteralWhenDirectTypingIsOffOrLanguageIsNotVietnamese() {
        val t=Terminal(); val s=session(t.port,direct=false)
        "tieengs".forEach { s.type(it.toString()) }; assertEquals("tieengs",t.screen.toString())
        val e=Terminal(); val en=session(e.port).apply { language=InputLanguage.ENGLISH }
        "tieengs".forEach { en.type(it.toString()) }; assertEquals("tieengs",e.screen.toString())
    }
    @Test fun rawEditorShowingDifferentTextStopsRewritingAndTypesLiterally() = run {
        val controller=Robolectric.buildActivity(Activity::class.java).setup()
        try {
            // Real EditText as the key/text sink; the host reports TYPE_NULL through EditorInfo.
            val edit=EditText(controller.get()).apply { inputType=1 }
            controller.get().setContentView(edit); edit.requestFocus()
            val info=EditorInfo().apply { inputType=0 }; val connection=edit.onCreateInputConnection(EditorInfo())
            val port=AndroidEditorPort({connection},{info},{ key -> edit.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN,key));edit.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP,key)) },{ connection?.commitText(it.toString(),1) })
            val s=session(port)
            "tieengs ".forEach { s.type(it.toString()) }
            assertEquals("tiếng ",edit.text.toString())
            "vie".forEach { s.type(it.toString()) }
            edit.setSelection(0) // cursor moved behind Luma's back
            s.type("e"); s.type(" ")
            // At the field start the editor reads "" (same as a text-less terminal), so the DELs hit nothing; earlier text is never touched.
            assertEquals("ê tiếng vie",edit.text.toString())
            s.selectionChanged();edit.setSelection(4) // a new word at a new cursor is verified against what is really there
            s.type("v"); s.type("e"); s.type("e")
            assertEquals("ê tivêếng vie",edit.text.toString())
        } finally { controller.pause().stop().destroy() }
    }
}
