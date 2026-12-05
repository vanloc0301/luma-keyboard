package dev.luma.keyboard.settings

import android.content.Context
import android.content.res.Configuration
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dev.luma.keyboard.engine.InputLanguage
import dev.luma.keyboard.engine.EnabledLanguages
import java.io.IOException
import org.json.JSONObject
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.keyboardStore by preferencesDataStore(name = "keyboard_settings")
enum class KeyboardTheme(val label: String) {
    SYSTEM("Tự động"), LIGHT("Sáng"), DARK("Tối"), GRAPHITE("Graphite · cảm hứng BlackBerry");

    fun isDark(uiMode: Int): Boolean = when (this) {
        LIGHT -> false
        DARK, GRAPHITE -> true
        SYSTEM -> (uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }
}
enum class OneHand { OFF, LEFT, RIGHT }

data class KeyboardPreferences(
    val language: InputLanguage = InputLanguage.TELEX,
    val enabledLanguages: List<InputLanguage> = EnabledLanguages.defaults,
    val theme: KeyboardTheme = KeyboardTheme.SYSTEM,
    val rowHeight: Int = 54,
    val keyScale: Int = 100,
    val landscapeRowHeight: Int = 36,
    val verticalGap: Int = 6,
    val sound: Boolean = false,
    val haptics: Boolean = true,
    val hapticStrength: Int = 35,
    val autoCap: Boolean = true,
    val doubleSpace: Boolean = true,
    val preview: Boolean = true,
    val oneHand: OneHand = OneHand.OFF,
    val recentEmoji: List<String> = emptyList(),
    val glide: Boolean = true,
    val handwritingTag: String = "zh-Hans",
    val options: TypingOptions=TypingOptions()
)

class SettingsStore(context: Context) {
    private val store = context.applicationContext.keyboardStore
    val preferences = store.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }.map { p ->
        val enabled=EnabledLanguages.normalize(p[stringPreferencesKey("enabledLanguages")]?.split('|')?.mapNotNull { name -> InputLanguage.entries.find { it.name==name } } ?: EnabledLanguages.defaults)
        KeyboardPreferences(
            language = EnabledLanguages.active(enumValue(p[stringPreferencesKey("language")], InputLanguage.TELEX),enabled),
            enabledLanguages=enabled,
            theme = enumValue(p[stringPreferencesKey("theme")], KeyboardTheme.SYSTEM),
            rowHeight = (p[intPreferencesKey("height")] ?: 54).coerceIn(42, 76),
            keyScale = (p[intPreferencesKey("keyScale")] ?: 100).coerceIn(70, 115),
            landscapeRowHeight=(p[intPreferencesKey("landscapeHeight")] ?: minOf((p[intPreferencesKey("height")] ?: 54)*2/3,40)).coerceIn(28,48),
            verticalGap=(p[intPreferencesKey("verticalGap")] ?: 6).coerceIn(2,12),
            sound = p[booleanPreferencesKey("sound")] ?: false,
            haptics = p[booleanPreferencesKey("haptics")] ?: true,
            hapticStrength = (p[intPreferencesKey("strength")] ?: 35).coerceIn(1, 100),
            autoCap = p[booleanPreferencesKey("autoCap")] ?: true,
            doubleSpace = p[booleanPreferencesKey("doubleSpace")] ?: true,
            preview = p[booleanPreferencesKey("preview")] ?: true,
            oneHand = enumValue(p[stringPreferencesKey("oneHand")], OneHand.OFF),
            recentEmoji = p[stringPreferencesKey("recent")]?.split('|')?.filter { it.isNotBlank() }?.take(32) ?: emptyList(),
            glide=p[booleanPreferencesKey("glide")] ?: true,
            handwritingTag=p[stringPreferencesKey("handwritingTag")] ?: "zh-Hans",
            options=OptionsCodec.decode(p[stringPreferencesKey("options")])
        )
    }
    suspend fun save(p: KeyboardPreferences) { store.edit {
        it[stringPreferencesKey("language")] = p.language.name
        it[stringPreferencesKey("enabledLanguages")]=EnabledLanguages.normalize(p.enabledLanguages).joinToString("|") { language -> language.name }
        it[stringPreferencesKey("theme")] = p.theme.name
        it[intPreferencesKey("height")] = p.rowHeight
        it[intPreferencesKey("keyScale")] = p.keyScale
        it[intPreferencesKey("landscapeHeight")]=p.landscapeRowHeight
        it[intPreferencesKey("verticalGap")]=p.verticalGap
        it[booleanPreferencesKey("sound")] = p.sound
        it[booleanPreferencesKey("haptics")] = p.haptics
        it[intPreferencesKey("strength")] = p.hapticStrength
        it[booleanPreferencesKey("autoCap")] = p.autoCap
        it[booleanPreferencesKey("doubleSpace")] = p.doubleSpace
        it[booleanPreferencesKey("preview")] = p.preview
        it[stringPreferencesKey("oneHand")] = p.oneHand.name
        it[booleanPreferencesKey("glide")]=p.glide
        it[stringPreferencesKey("handwritingTag")]=p.handwritingTag
        it[stringPreferencesKey("options")]=OptionsCodec.encode(p.options)
    } }
    suspend fun setLanguage(language: InputLanguage) { store.edit {
        val key=stringPreferencesKey("enabledLanguages")
        val enabled=EnabledLanguages.normalize(it[key]?.split('|')?.mapNotNull { name -> InputLanguage.entries.find { l -> l.name==name } } ?: EnabledLanguages.defaults)
        it[key]=(enabled+language).distinct().joinToString("|") { l -> l.name }
        it[stringPreferencesKey("language")] = language.name
    } }
    suspend fun setEnabled(language: InputLanguage,enabled: Boolean) { store.edit {
        val key=stringPreferencesKey("enabledLanguages")
        val old=EnabledLanguages.normalize(it[key]?.split('|')?.mapNotNull { name -> InputLanguage.entries.find { l -> l.name==name } } ?: EnabledLanguages.defaults)
        val updated=if(enabled) (old+language).distinct() else old.filter { l -> l!=language }.ifEmpty { old }
        it[key]=updated.joinToString("|") { l -> l.name }
        val active=enumValue(it[stringPreferencesKey("language")],InputLanguage.TELEX)
        it[stringPreferencesKey("language")]=EnabledLanguages.active(active,updated).name
    } }
    suspend fun rememberEmoji(emoji: String) { store.edit {
        val key = stringPreferencesKey("recent")
        val old = it[key]?.split('|') ?: emptyList()
        it[key] = (listOf(emoji) + old.filter { oldEmoji -> oldEmoji != emoji }).take(32).joinToString("|")
    } }
    suspend fun clearRecent() { store.edit { it.remove(stringPreferencesKey("recent")) } }
    private inline fun <reified E : Enum<E>> enumValue(value: String?, fallback: E) = enumValues<E>().find { it.name == value } ?: fallback
}

internal object OptionsCodec {
    fun encode(o: TypingOptions)=JSONObject().apply {
        put("numberRow",o.numberRow);put("passwordNumberRow",o.passwordNumberRow);put("emojiKey",o.emojiKey);put("languageKey",o.languageKey)
        put("commaKey",o.commaKey);put("periodKey",o.periodKey);put("font",o.font);put("systemFontSize",o.systemFontSize);put("fontSize",o.fontSize);put("emojiSize",o.emojiSize)
        put("suggestionStrip",o.suggestionStrip);put("autoSpacePunctuation",o.autoSpacePunctuation);put("apostropheReturn",o.apostropheReturn)
        put("longPressSymbols",o.longPressSymbols);put("flickSymbols",o.flickSymbols);put("flickThreshold",o.flickThreshold);put("soundVolume",o.soundVolume)
        put("longPressDelay",o.longPressDelay);put("capsLock",o.capsLock);put("deleteGlideWord",o.deleteGlideWord)
        put("autoCorrection",o.autoCorrection);put("checkSpelling",o.checkSpelling);put("checkGrammar",o.checkGrammar);put("blockOffensive",o.blockOffensive);put("suggestWords",o.suggestWords)
        put("clipboardEnabled",o.clipboardEnabled);put("clipboardSuggestions",o.clipboardSuggestions);put("clipboardEntities",o.clipboardEntities);put("clipboardScreenshots",o.clipboardScreenshots)
        put("voiceEnabled",o.voiceEnabled);put("smartTouch",o.smartTouch);put("flickWords",o.flickWords)
        put("topToolbar",o.topToolbar);put("symbolHints",o.symbolHints);put("atKeyInsteadOfEmoji",o.atKeyInsteadOfEmoji)
        put("swipeToDismiss",o.swipeToDismiss)
        put("trackpadDelay",o.trackpadDelay);put("directTyping",o.directTyping);put("ios26Style",o.ios26Style)
        put("translationToolbar",o.translationToolbar)
    }.toString()
    fun decode(raw: String?): TypingOptions=runCatching {
        val j=JSONObject(raw ?: "{}");val d=TypingOptions()
        TypingOptions(j.optBoolean("numberRow",d.numberRow),j.optBoolean("passwordNumberRow",d.passwordNumberRow),j.optBoolean("emojiKey",true),j.optBoolean("languageKey",true),
            j.optBoolean("commaKey",false),j.optBoolean("periodKey",false),j.optString("font","Inter").takeIf { it in listOf("Inter","Hệ thống","Serif","Monospace") } ?: "Inter",
            j.optBoolean("systemFontSize",true),j.optInt("fontSize",100).coerceIn(80,140),j.optInt("emojiSize",100).coerceIn(80,150),j.optBoolean("suggestionStrip",true),
            j.optBoolean("autoSpacePunctuation",false),j.optBoolean("apostropheReturn",true),j.optBoolean("longPressSymbols",false),j.optBoolean("flickSymbols",false),
            j.optInt("flickThreshold",24).coerceIn(12,48),j.optInt("soundVolume",25).coerceIn(0,100),j.optInt("longPressDelay",420).coerceIn(200,800),j.optBoolean("capsLock",true),j.optBoolean("deleteGlideWord",true),j.optBoolean("autoCorrection",false),j.optBoolean("checkSpelling",false),j.optBoolean("checkGrammar",false),j.optBoolean("blockOffensive",true),j.optBoolean("suggestWords",true))
    }.map { o -> val j=JSONObject(raw ?: "{}");o.copy(clipboardEnabled=j.optBoolean("clipboardEnabled",false),clipboardSuggestions=j.optBoolean("clipboardSuggestions",true),clipboardEntities=j.optBoolean("clipboardEntities",true),clipboardScreenshots=j.optBoolean("clipboardScreenshots",false),voiceEnabled=j.optBoolean("voiceEnabled",true),smartTouch=j.optBoolean("smartTouch",true),flickWords=j.optBoolean("flickWords",o.flickWords),topToolbar=j.optBoolean("topToolbar",o.topToolbar),symbolHints=j.optBoolean("symbolHints",false),atKeyInsteadOfEmoji=j.optBoolean("atKeyInsteadOfEmoji",false),swipeToDismiss=j.optBoolean("swipeToDismiss",o.swipeToDismiss),
        trackpadDelay=j.optInt("trackpadDelay",350).coerceIn(150,800),directTyping=j.optBoolean("directTyping",true),ios26Style=j.optBoolean("ios26Style",true),
        translationToolbar=j.optBoolean("translationToolbar",true)) }.getOrDefault(TypingOptions())
}
