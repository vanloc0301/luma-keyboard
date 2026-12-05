package dev.luma.keyboard

import dev.luma.keyboard.emoji.EmojiRepository
import dev.luma.keyboard.engine.InputLanguage
import dev.luma.keyboard.settings.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class SettingsAndEmojiTest {
    @Test fun settingsAndEmojiRecentsPersistThroughDatastore() = runBlocking {
        val store=SettingsStore(RuntimeEnvironment.getApplication())
        val expected=KeyboardPreferences(language=InputLanguage.VNI,theme=KeyboardTheme.DARK,rowHeight=60,keyScale=95,options=TypingOptions(smartTouch=false),sound=true,haptics=false,hapticStrength=60,autoCap=false,doubleSpace=false,preview=false,oneHand=OneHand.LEFT)
        store.save(expected)
        assertEquals(expected,store.preferences.first())
        store.rememberEmoji("😀");store.rememberEmoji("🇻🇳");store.rememberEmoji("😀")
        assertEquals(listOf("😀","🇻🇳"),store.preferences.first().recentEmoji)
        store.clearRecent();assertTrue(store.preferences.first().recentEmoji.isEmpty())
        store.save(KeyboardPreferences())
    }
    @Test fun bundledEmojiAreUniqueAndSearchWorksOfflineInVietnameseAndEnglish() {
        val repo=EmojiRepository.load(RuntimeEnvironment.getApplication())
        assertEquals(3773,repo.entries.size)
        assertEquals(repo.entries.size,repo.entries.map { it.glyph }.distinct().size)
        assertTrue(repo.search("Việt Nam").any { it.glyph=="🇻🇳" })
        assertTrue(repo.search("Viet Nam").any { it.glyph=="🇻🇳" })
        assertTrue(repo.search("cười").isNotEmpty())
        assertTrue(repo.search("heart").any { it.glyph=="❤️" })
        assertEquals(listOf("🇻🇳"),repo.group(0,listOf("🇻🇳")).map { it.glyph })
    }
    @Test fun extendedOptionsRoundtripAndMalformedOrOutOfRangeValuesAreSafe() {
        val o=TypingOptions(numberRow=true,passwordNumberRow=true,emojiKey=false,languageKey=false,commaKey=true,periodKey=true,font="Serif",systemFontSize=false,fontSize=120,emojiSize=130,suggestionStrip=false,autoSpacePunctuation=true,apostropheReturn=false,longPressSymbols=true,flickSymbols=true,flickThreshold=36,soundVolume=70,longPressDelay=300,capsLock=false,deleteGlideWord=false)
        assertEquals(o,OptionsCodec.decode(OptionsCodec.encode(o)))
        assertEquals(TypingOptions(),OptionsCodec.decode("broken"))
        assertTrue(OptionsCodec.decode("{}").flickWords)
        assertFalse(OptionsCodec.decode("{\"flickWords\":false}").flickWords)
        assertTrue(OptionsCodec.decode("{}").topToolbar)
        assertTrue(OptionsCodec.decode("{}").swipeToDismiss)
        assertFalse(OptionsCodec.decode("{\"topToolbar\":false}").topToolbar)
        val clamped=OptionsCodec.decode("{\"fontSize\":9999,\"longPressDelay\":-5,\"font\":\"bad\"}")
        assertEquals(140,clamped.fontSize);assertEquals(200,clamped.longPressDelay);assertEquals("Inter",clamped.font)
    }
    @Test fun personalDictionarySupportsCreateUpdateDeleteAndLanguageScope() = runBlocking {
        val d=PersonalDictionary(RuntimeEnvironment.getApplication())
        d.put("by the way","btw","en","test-entry")
        assertEquals("by the way",d.entries.first().first { it.id=="test-entry" }.word)
        d.put("on my way","omw","*","test-entry")
        assertEquals(1,d.entries.first().count { it.id=="test-entry" });assertEquals("*",d.entries.first().first { it.id=="test-entry" }.language)
        d.delete("test-entry");assertFalse(d.entries.first().any { it.id=="test-entry" })
    }
}
