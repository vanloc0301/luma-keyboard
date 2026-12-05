package dev.luma.keyboard.ui

import dev.luma.keyboard.engine.EditorPolicy
import dev.luma.keyboard.engine.InputLanguage
import dev.luma.keyboard.settings.KeyboardPreferences

enum class LayoutMode { LETTERS, NUMBERS, SYMBOLS, NUMBER_PAD, EMOJI }
data class KeySpec(val value: String, val weight: Float = 1f, val label: String = value)
object KeyboardLayout {
    private val numberRows=listOf("1234567890","-/:;()\$&@\"",".,?!'")
    private val symbolRows=listOf("[]{}#%^*+=","_\\|~<>€£¥•",".,?!'")

    fun rows(mode: LayoutMode, policy: EditorPolicy,language: InputLanguage=InputLanguage.TELEX,
        prefs: KeyboardPreferences=KeyboardPreferences(),toolbar: Boolean=prefs.options.topToolbar && policy.compose && !policy.noLearning): List<List<KeySpec>> {
        fun letters(s: String) = s.map { KeySpec(it.toString()) }
        val alphabet=(if(policy.email || policy.url || policy.password) InputLanguage.ENGLISH else language).letterRows
        val o=prefs.options
        val shortcuts=toolbar && mode==LayoutMode.LETTERS
        val lowerAt=mode==LayoutMode.LETTERS && o.atKeyInsteadOfEmoji
        val lowerEmoji=o.emojiKey && !lowerAt && (!toolbar || mode==LayoutMode.LETTERS)
        val comma=o.commaKey
        val period=o.periodKey || shortcuts
        val bottom = if(policy.password) listOf(KeySpec("MODE",1.5f,"?123"),KeySpec("SPACE",6f,"space"),KeySpec("RETURN",2.5f,policy.actionLabel)) else buildList {
            add(KeySpec("MODE",1.25f,"?123"))
            if(lowerAt)add(KeySpec("@",1.25f)) else if(lowerEmoji)add(KeySpec("EMOJI",1.25f,"Emoji"))
            if(comma)add(KeySpec(",",.8f))
            add(KeySpec("SPACE",5f+(if(lowerAt || lowerEmoji)0f else 1.25f)-(if(comma).8f else 0f)-(if(period).8f else 0f),"space"))
            if(period)add(KeySpec(".",.8f))
            add(KeySpec("RETURN",2.5f,policy.actionLabel))
        }
        return when(mode) {
            LayoutMode.LETTERS -> (if(numberRow(policy,prefs))listOf(letters("1234567890"))else emptyList()) + listOf(letters(alphabet[0]), letters(alphabet[1]), listOf(KeySpec("SHIFT",1.25f),KeySpec("EMPTY",.25f)) + letters(alphabet[2]) + listOf(KeySpec("EMPTY",.25f),KeySpec("DELETE",1.25f)),
                when {
                    policy.email -> listOf(KeySpec("MODE",1.2f,"?123"),KeySpec("@"),KeySpec("SPACE",4f,"space"),KeySpec("."),KeySpec("RETURN",2.5f,policy.actionLabel))
                    policy.url -> listOf(KeySpec("MODE",1.2f,"?123"),KeySpec("@"),KeySpec("."),KeySpec("SPACE",4f,"space"),KeySpec("RETURN",2.5f,policy.actionLabel))
                    else -> bottom
                })
            LayoutMode.NUMBERS -> listOf(letters(numberRows[0]), letters(if(o.symbolHints)numberRows[1] else numberRows[1].replace('$','₫')), listOf(KeySpec("SYMBOLS",1.25f,"#+=")) + letters(numberRows[2]).map { it.copy(weight=1.5f) } + KeySpec("DELETE",1.25f), bottom.map { if(it.value=="MODE") it.copy(label="ABC") else it })
            LayoutMode.SYMBOLS -> listOf(letters(symbolRows[0]), letters(symbolRows[1]),listOf(KeySpec("SYMBOLS",1.25f,"123")) + letters(symbolRows[2]).map { it.copy(weight=1.5f) } + KeySpec("DELETE",1.25f),bottom.map { if(it.value=="MODE") it.copy(label="ABC") else it })
            LayoutMode.NUMBER_PAD -> listOf(letters("123"),letters("456"),letters("789"),listOf(
                KeySpec(if(policy.phone) "+" else if(policy.decimal) "." else if(policy.signed) "-" else "EMPTY"),KeySpec("0"),KeySpec("DELETE")),
                if(policy.phone) listOf(KeySpec("*"),KeySpec("#"),KeySpec("RETURN",label=policy.actionLabel)) else if(policy.signed && policy.decimal) listOf(KeySpec("-"),KeySpec("RETURN",2f,policy.actionLabel)) else listOf(KeySpec("RETURN",label=policy.actionLabel)))
            LayoutMode.EMOJI -> emptyList()
        }
    }
    fun numberRow(policy: EditorPolicy,prefs: KeyboardPreferences)=if(policy.password)prefs.options.passwordNumberRow else prefs.options.numberRow
    /** Position-aligned to the number and symbol pages. Extra bottom-row slots expose quote and ellipsis. */
    fun positionSymbols(key: String,language: InputLanguage): List<String> {
        val letter=key.singleOrNull() ?: return emptyList()
        for((row,letters) in language.letterRows.withIndex()) {
            val column=letters.indexOf(letter)
            if(column<0)continue
            val primary=numberRows[row].getOrNull(column) ?: if(row==2)"\"…".getOrNull(column-5) else null
            val alternate=symbolRows[row].getOrNull(column)
            return listOfNotNull(primary,alternate).distinct().map(Char::toString)
        }
        return emptyList()
    }
    fun symbolFor(key: String): String? {
        val chars="qwertyuiopasdfghjklzxcvbnm"
        val symbols=listOf("1","2","3","4","5","6","7","8","9","0","@","#","$","%","&","*","-","+","=","_","/",":",";","!","?",".")
        return chars.indexOf(key.lowercase()).takeIf { it>=0 }?.let { symbols[it] }
    }
    fun alternativeCharacters(key: String): List<String> = when(key.lowercase()) {
        "a" -> listOf("a","à","á","ả","ã","ạ","ă","â","ä","å","ą")
        "e" -> listOf("e","è","é","ẻ","ẽ","ẹ","ê","ë","ę")
        "i" -> listOf("i","ì","í","ỉ","ĩ","ị")
        "o" -> listOf("o","ò","ó","ỏ","õ","ọ","ô","ơ","ö","ø")
        "u" -> listOf("u","ù","ú","ủ","ũ","ụ","ư","ü")
        "y" -> listOf("y","ỳ","ý","ỷ","ỹ","ỵ")
        "d" -> listOf("d","đ")
        "n" -> listOf("n","ñ","ń")
        "c" -> listOf("c","ç","ć","č")
        "s" -> listOf("s","ß","ś","š")
        "l" -> listOf("l","ł")
        "z" -> listOf("z","ź","ż","ž")
        "е" -> listOf("е","ё")
        "и" -> listOf("и","й")
        "і" -> listOf("і","ї")
        "." -> listOf(".","…")
        "-" -> listOf("-","–","—")
        "₫" -> listOf("₫","$","€","£","¥")
        "$" -> listOf("$","₫","€","£","¥")
        else -> emptyList()
    }
}
