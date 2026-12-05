package dev.luma.keyboard.engine

import java.text.Normalizer

/**
 * Structural check for one Vietnamese syllable (initial + vowel cluster + final), used to undo Telex on foreign
 * words such as "google" → "gôgle". Tones are ignored; elongated vowels ("lộiii") count as valid.
 */
object VietnameseSpelling {
    private val initials=listOf("ngh","ng","nh","ch","gh","gi","kh","ph","qu","th","tr","b","c","d","đ","g","h","k","l","m","n","p","r","s","t","v","x")
    private val vowels=setOf(
        "a","ă","â","e","ê","i","o","ô","ơ","u","ư","y",
        "ai","ao","au","ay","âu","ây","eo","êu","ia","iê","iu","oa","oă","oe","oi","ôi","ơi","oo","ua","uâ","uê","ui","uô","uơ","uy","ưa","ưi","ươ","ưu","yê",
        "iêu","yêu","oai","oay","oeo","uây","uôi","ươi","ươu","uya","uyê","uyu","oao")
    /** Clusters ending in a glide cannot take a final consonant. */
    private val open=setOf("ai","ao","au","ay","âu","ây","eo","êu","ia","iu","oi","ôi","ơi","ua","ui","ưa","ưi","ưu","iêu","yêu","oai","oay","oeo","uây","uôi","ươi","ươu","uya","uyu","oao")
    private val finals=listOf("ng","nh","ch","c","m","n","p","t")
    private val vowelChars="aăâeêioôơuưy"
    private fun stripTones(word: String): String {
        val decomposed=Normalizer.normalize(word.lowercase(),Normalizer.Form.NFD)
        // Keep breve/circumflex/horn (U+0306, U+0302, U+031B); drop the five tone marks.
        val kept=decomposed.filterNot {it in "̣̀́̃̉"}
        return Normalizer.normalize(kept,Normalizer.Form.NFC)
    }
    fun valid(word: String): Boolean {
        val w=stripTones(word)
        if(w.isEmpty() || w.any {!it.isLetter()})return false
        val initial=initials.firstOrNull {w.startsWith(it) && (it!="gi" || w.length==2 || w[2] in vowelChars)} ?: ""
        var rest=w.substring(initial.length)
        if(rest.isEmpty())return initial=="gi"
        // Elongated typing ("lộiii", "điiii") repeats the last vowel; collapse before matching.
        while(rest.length>1 && rest.last()==rest[rest.length-2] && rest.last() in vowelChars)rest=rest.dropLast(1)
        val final=finals.firstOrNull {rest.endsWith(it) && rest.length>it.length} ?: ""
        val cluster=rest.dropLast(final.length)
        if(cluster !in vowels)return false
        if(final.isNotEmpty() && cluster in open)return false
        if(initial=="qu" && cluster.startsWith("u"))return false
        return true
    }
}
