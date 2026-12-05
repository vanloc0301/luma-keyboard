package dev.luma.keyboard

import dev.luma.keyboard.engine.EditorPolicy
import dev.luma.keyboard.settings.KeyboardPreferences
import dev.luma.keyboard.settings.TypingOptions
import dev.luma.keyboard.ui.*
import org.junit.Assert.*
import org.junit.Test

class KeyboardLayoutTest {
    @Test fun allNormalLayoutsContainDeleteSpaceReturnAndSwitch() {
        for(mode in listOf(LayoutMode.LETTERS,LayoutMode.NUMBERS,LayoutMode.SYMBOLS)) {
            val keys=KeyboardLayout.rows(mode,EditorPolicy(1)).flatten().map { it.value }
            for(required in listOf("DELETE","SPACE","RETURN","MODE")) assertTrue("$mode $required",required in keys)
        }
    }
    @Test fun passwordAndNumericLayoutsDoNotExposeEmoji() {
        assertFalse(KeyboardLayout.rows(LayoutMode.LETTERS,EditorPolicy(0x81)).flatten().any { it.value=="EMOJI" })
        assertFalse(KeyboardLayout.rows(LayoutMode.NUMBER_PAD,EditorPolicy(2)).flatten().any { it.value=="EMOJI" })
    }
    @Test fun emailAndAtPreferenceReplaceOnlyTheBottomEmojiKey() {
        val prefs=KeyboardPreferences(options=TypingOptions(topToolbar=true))
        fun bottom(policy: EditorPolicy,settings: KeyboardPreferences) =
            KeyboardLayout.rows(LayoutMode.LETTERS,policy,prefs=settings).last().map { it.value }
        assertEquals(listOf("MODE","EMOJI","SPACE",".","RETURN"),bottom(EditorPolicy(1),prefs))
        assertEquals(listOf("MODE","@","SPACE",".","RETURN"),bottom(EditorPolicy(0x21),prefs))
        val at=prefs.copy(options=prefs.options.copy(atKeyInsteadOfEmoji=true))
        assertEquals(listOf("MODE","@","SPACE",".","RETURN"),bottom(EditorPolicy(1),at))
    }
    @Test fun signedDecimalAndPhoneHaveCorrectKeys() {
        assertTrue(KeyboardLayout.rows(LayoutMode.NUMBER_PAD,EditorPolicy(0x2002)).flatten().any { it.value=="." })
        assertTrue(KeyboardLayout.rows(LayoutMode.NUMBER_PAD,EditorPolicy(0x1002)).flatten().any { it.value=="-" })
        assertTrue(KeyboardLayout.rows(LayoutMode.NUMBER_PAD,EditorPolicy(3)).flatten().any { it.value=="#" })
        val both=KeyboardLayout.rows(LayoutMode.NUMBER_PAD,EditorPolicy(0x3002)).flatten().map { it.value }
        assertTrue("." in both);assertTrue("-" in both)
    }
}
