package dev.luma.keyboard.engine

import java.util.Locale
import kotlin.math.pow

/** Offline next-key weights from lexicon prefix mass. No typed-history learning or editor IPC. */
class NextKeyModel(words: List<LexiconWord>) {
    private val spellings: List<String>
    private val mass: DoubleArray
    init {
        val sorted=words.filter {it.text.isNotEmpty()}.map {it.text.lowercase(Locale.ROOT) to it.frequency}.sortedBy {it.first}
        spellings=sorted.map {it.first}
        mass=DoubleArray(sorted.size+1)
        for(i in sorted.indices)mass[i+1]=mass[i]+10.0.pow(sorted[i].second.toDouble().coerceIn(0.0,8.0))
    }
    private fun prefixMass(prefix: String): Double {
        if(prefix.isEmpty())return 0.0
        var low=0;var high=spellings.size
        while(low<high){val middle=(low+high) ushr 1;if(spellings[middle]<prefix)low=middle+1 else high=middle}
        val start=low;high=spellings.size
        while(low<high){val middle=(low+high) ushr 1;val word=spellings[middle];if(word.startsWith(prefix) || word<prefix)low=middle+1 else high=middle}
        return (mass[low]-mass[start]).coerceAtLeast(0.0)
    }
    /** Empty [raw] = word-start distribution (first-letter mass), so the first tap of a word is helped too. */
    fun predict(raw: String,language: InputLanguage,checkActive: ()->Unit={}): Map<Char,Double> {
        if(raw.length>=64 || language.glideTag==null)return emptyMap()
        val values=LinkedHashMap<Char,Double>()
        val lower=raw.lowercase(Locale.ROOT)
        for(c in letters.getValue(language)) {
            checkActive()
            // Telex/VNI modifiers may change existing vowels; appending to rendered text would be wrong.
            val prefix=if(language.vietnamese)VietnameseComposer.render(lower+c,language)else lower+c
            values[c]=prefixMass(prefix)
        }
        val total=values.values.sum()
        if(total<=0.0)return emptyMap()
        return values.mapValues {it.value/total}
    }
    companion object {private val letters=InputLanguage.entries.associateWith {it.letterRows.joinToString("").toSet().toCharArray()}}
}
