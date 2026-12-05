package dev.luma.keyboard.engine

import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

data class PersonalWord(val id: String,val word: String,val shortcut: String="",val language: String="vi")
data class WordAdvice(
    val words: List<String>,
    val correction: String?=null,
    val misspelled: Boolean=false,
    val flickWords: List<FlickWord> = emptyList()
)

/** Immutable indexes keep completion/correction bounded; no implicit learning or per-query corpus sorting. */
class WordSuggestions(words: List<LexiconWord>) {
    private data class Entry(val text: String,val lower: String,val frequency: Float,val rank: Int,val blocked: Boolean)
    private data class Boundary(val length: Int,val char: Char)
    private val ranked=words.sortedByDescending {it.frequency}.mapIndexed {i,w->Entry(w.text,w.text.lowercase(Locale.ROOT),w.frequency,i,offensive(w.text))}
    private val frequencies=ranked.associate {it.lower to it.frequency}
    private val prefixes=ranked.filter {it.text.isNotEmpty()}.groupBy {caseKey(it.text.first())}
    private val starts=ranked.filter {it.text.isNotEmpty()}.groupBy {Boundary(it.text.length,it.text.first())}
    private val ends=ranked.filter {it.text.isNotEmpty()}.groupBy {Boundary(it.text.length,it.text.last())}
    private val emptyFiltered=WordAdvice(ranked.filterNot {it.blocked}.take(3).map {it.text})
    private val emptyUnfiltered=WordAdvice(ranked.take(3).map {it.text})
    fun known(word: String,personal: List<PersonalWord>)=word.lowercase(Locale.ROOT) in frequencies || personal.any {it.word.equals(word,true)}
    fun advise(raw: String,personal: List<PersonalWord>,blockOffensive: Boolean=true,checkActive: ()->Unit={}): WordAdvice {
        checkActive()
        if(raw.isEmpty())return if(blockOffensive)emptyFiltered else emptyUnfiltered
        val lower=raw.lowercase(Locale.ROOT)
        val exact=lower in frequencies || personal.any {it.word.equals(raw,true)}
        val shortcut=personal.firstOrNull {it.shortcut.isNotBlank() && it.shortcut.equals(raw,true)}?.word
        var visited=0
        val completion=ArrayList<String>(3)
        for(word in personal) {
            if(word.word.startsWith(lower,true) && (!blockOffensive || !offensive(word.word)) && word.word !in completion)completion.add(word.word)
            if(completion.size==3)break
        }
        if(completion.size<3)for(entry in prefixes[caseKey(lower.first())].orEmpty()) {
            if(visited++ and 63==0)checkActive()
            if(entry.text.startsWith(lower,true) && (!blockOffensive || !entry.blocked) && entry.text !in completion)completion.add(entry.text)
            if(completion.size==3)break
        }
        val near=ArrayList<Entry>(3)
        fun score(entry: Entry)=entry.frequency-if(entry.text.last()!=lower.last())1.4f else 0f
        fun better(a: Entry,b: Entry): Boolean {val difference=score(a).compareTo(score(b));return difference>0 || (difference==0 && a.rank<b.rank)}
        if(!exact && raw.length>=4)for(length in raw.length-1..raw.length+1) {
            val first=starts[Boundary(length,lower.first())].orEmpty()
            val last=ends[Boundary(length,lower.last())].orEmpty()
            var i=0;var j=0
            while(i<first.size || j<last.size) {
                // Both lists retain corpus rank. Merge removes entries sharing both boundaries without a set.
                val a=first.getOrNull(i);val b=last.getOrNull(j)
                val entry=when {a==null->{j++;b!!};b==null->{i++;a};a.rank<b.rank->{i++;a};a.rank>b.rank->{j++;b};else->{i++;j++;a}}
                if(visited++ and 63==0)checkActive()
                if(blockOffensive && entry.blocked || distanceOne(lower,entry.lower)>1)continue
                var at=0;while(at<near.size && !better(entry,near[at]))at++
                if(at<3){near.add(at,entry);if(near.size>3)near.removeAt(3)}
            }
        }
        val correction=shortcut ?: near.firstOrNull {(frequencies[it.lower] ?: 0f)>=4.2f}?.text
        val result=(listOfNotNull(shortcut)+raw+completion+near.map {it.text}).distinct().take(3).map {preserveCase(raw,it)}
        return WordAdvice(result,correction?.let {preserveCase(raw,it)},!exact && raw.length>=3)
    }
    companion object {
        private val excluded=setOf("fuck","fucking","shit","bitch","cunt","địt","đụ","lồn","cặc")
        private fun caseKey(c: Char)=c.uppercaseChar().lowercaseChar()
        fun offensive(word: String)=word.lowercase(Locale.ROOT) in excluded
        fun preserveCase(raw: String,word: String)=if(raw.length>1 && raw.all {!it.isLetter() || it.isUpperCase()})word.uppercase()else if(raw.firstOrNull()?.isUpperCase()==true)word.replaceFirstChar {it.titlecase()}else word
        /** Exact for edit/adjacent-transposition distance <=1; the caller only needs the bounded result. */
        private fun distanceOne(a: String,b: String): Int {
            if(abs(a.length-b.length)>1)return 2
            var i=0;val common=min(a.length,b.length)
            while(i<common && a[i]==b[i])i++
            if(i==common)return if(a.length==b.length)0 else 1
            fun equalTail(ai: Int,bi: Int): Boolean {var x=ai;var y=bi;while(x<a.length && y<b.length){if(a[x++]!=b[y++])return false};return x==a.length && y==b.length}
            return if(a.length==b.length) {
                if(equalTail(i+1,i+1) || (i+1<a.length && a[i]==b[i+1] && a[i+1]==b[i] && equalTail(i+2,i+2)))1 else 2
            }else if(a.length>b.length){if(equalTail(i+1,i))1 else 2}else if(equalTail(i,i+1))1 else 2
        }
        fun distance(a: String,b: String,limit: Int): Int {
            if(limit==1)return distanceOne(a,b)
            if(abs(a.length-b.length)>limit)return limit+1
            var older=IntArray(b.length+1);var prev=IntArray(b.length+1){it}
            for(i in a.indices) {
                val cur=IntArray(b.length+1);cur[0]=i+1
                for(j in b.indices) {
                    cur[j+1]=min(min(cur[j]+1,prev[j+1]+1),prev[j]+if(a[i]==b[j])0 else 1)
                    if(i>0 && j>0 && a[i]==b[j-1] && a[i-1]==b[j])cur[j+1]=min(cur[j+1],older[j-1]+1)
                }
                older=prev;prev=cur
            }
            return prev.last()
        }
    }
}
