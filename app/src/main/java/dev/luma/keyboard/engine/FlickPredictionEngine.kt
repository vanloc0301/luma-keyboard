package dev.luma.keyboard.engine

import java.text.Normalizer
import java.util.Locale
import kotlin.math.ln

/** iBBKey's ranker. The editor's spell checker and traditional suggestion strip use their own engine. */
class FlickPredictionEngine(
    lexicon: List<LexiconWord>,
    private val continuations: Map<String,List<String>>,
    private val phrases: PhrasePredictions
) {
    private val frequencies=lexicon.associate { it.text.lowercase(Locale.ROOT) to it.frequency }
    private val common=lexicon.sortedByDescending(LexiconWord::frequency).take(36).map(LexiconWord::text)
    private val byPrefix=buildMap<String,MutableList<String>> {
        for(word in lexicon.sortedByDescending(LexiconWord::frequency)) {
            val folded=TypingMemory.fold(word.text)
            for(length in 1..minOf(MAX_PREFIX,folded.length)) {
                val matches=getOrPut(folded.take(length)) { ArrayList(3) }
                if(matches.size<PREFIX_LIMIT)matches.add(word.text)
            }
        }
    }
    private val foldedContexts=continuations.keys.groupBy { TypingMemory.fold(it) }

    fun predict(raw: String,prior: List<String>,personal: List<PersonalWord>,memory: TypingMemory,
        language: String,blockOffensive: Boolean,reservedKey: Char?=null): List<FlickWord> {
        val normalized=Normalizer.normalize(raw,Normalizer.Form.NFC)
        val folded=TypingMemory.fold(normalized)
        val explicitAccents=folded!=normalized.lowercase(Locale.ROOT)
        val contextScores=contextScores(prior)
        val wordCounts=memory.words.asSequence().filter { it.language==language }.associate { it.word to it.count }
        val previous=prior.lastOrNull()
        val pairCounts=memory.pairs.asSequence().filter { it.language==language && it.previous==previous }
            .associate { it.word to it.count }
        val contextKeys=(2..minOf(3,prior.size)).associate {depth->TypingMemory.contextKey(prior.takeLast(depth)) to depth}
        val familiar=memory.transitions.asSequence().filter {it.language==language && it.context in contextKeys && it.count>=2}
            .groupBy(LearnedTransition::word).mapValues {(_,matches)->matches.maxOf {16f+contextKeys.getValue(it.context)*3f+ln(1f+it.count)*4f}}
        val custom=personal.asSequence().filter { normalized.isNotEmpty() && !it.word.contains(' ') }
            .associate { it.word.lowercase(Locale.ROOT) to it.word }
        val base=if(folded.isEmpty())common else byPrefix[folded].orEmpty()
        val typedExact=normalized.lowercase(Locale.ROOT)
        val candidates=(custom.values+base+contextScores.keys+wordCounts.keys+pairCounts.keys+familiar.keys+
            listOf(typedExact).filter { language=="vi" && !explicitAccents && it.length>=2 && PredictionContext.isWord(it) })
            .distinctBy { it.lowercase(Locale.ROOT) }
        val ranked=candidates.asSequence().filter { word ->
            val matches=folded.isEmpty() || if(explicitAccents)word.startsWith(normalized,true) else TypingMemory.fold(word).startsWith(folded)
            matches && (folded.isNotEmpty() || !word.equals(previous,true)) &&
                (!word.equals(normalized,true) || language=="vi" && !explicitAccents) &&
                (!blockOffensive || !WordSuggestions.offensive(word))
        }.sortedByDescending { word ->
            val lower=word.lowercase(Locale.ROOT)
            val frequency=frequencies[lower] ?: if(lower in contextScores)5f else 0f
            val habit=wordCounts[lower]?.let { ln(1f+it)*3.3f } ?: 0f
            val pair=pairCounts[lower]?.let {if(it==1)5f else 12f+ln(1f+it)*3.5f} ?: 0f
            val exactPrefix=if(normalized.isNotEmpty() && lower!=typedExact && word.startsWith(normalized,true))1.2f else 0f
            val confirmedSpelling=if(lower==typedExact && lower in wordCounts)12f else 0f
            val contextEvidence=(contextScores[lower] ?: 0f)+pair+(familiar[lower] ?: 0f)
            val shortPrefixEvidence=if(folded.length in 1..2)contextEvidence*.22f else 0f
            val genericPenalty=if(folded.isEmpty() && prior.isNotEmpty() && contextEvidence==0f)5f else 0f
            val recentPenalty=if(folded.isEmpty() && lower in prior && lower !in familiar)3f else 0f
            frequency+contextEvidence+shortPrefixEvidence+habit+exactPrefix+confirmedSpelling-genericPenalty-recentPenalty+
                (if(lower in custom)7f else 0f)
        }.toList()
        val shortcut=personal.firstOrNull {
            folded.isNotEmpty() && it.shortcut.isNotEmpty() && it.shortcut.equals(normalized,true)
        }?.word?.takeIf { !blockOffensive || it.split(' ').none(WordSuggestions::offensive) }
        val phrase=phrases.suggest(normalized,prior,memory,language,blockOffensive)
            ?.takeUnless {folded.isEmpty() && it.substringBefore(' ').equals(previous,true)}
        val contextual=if(folded.isEmpty() && prior.isNotEmpty())ranked.filter {
            val word=it.lowercase(Locale.ROOT)
            word in contextScores || word in pairCounts || word in familiar || (wordCounts[word] ?: 0)>=3
        } else emptyList()
        val diverse=if(contextual.isEmpty())ranked else {
            val seen=contextual.toHashSet()
            contextual+ranked.asSequence().filterNot {it in seen}.take(2).toList()
        }
        val choices=(listOfNotNull(shortcut,phrase)+diverse).distinct()
            .filter { it.length<=MAX_DISPLAY_LENGTH }
        val contextualChoices=if(prior.isEmpty())emptySet() else choices.filterTo(mutableSetOf()) {word->
            val first=word.substringBefore(' ').lowercase(Locale.ROOT)
            word==phrase || first in contextScores || first in pairCounts || first in familiar
        }
        return FlickWord.place(normalized,folded,choices,contextualChoices,reservedKey).map {candidate->
            val first=candidate.word.substringBefore(' ').lowercase(Locale.ROOT)
            if(first in familiar && candidate.word==phrase)candidate.copy(emphasized=true) else candidate
        }
    }

    /** Conservative Vietnamese boundary correction using the same context and personal counts as flick. */
    fun correctVietnamese(raw: String,prior: List<String>,personal: List<PersonalWord>,memory: TypingMemory,
        blockOffensive: Boolean): String? {
        val word=Normalizer.normalize(raw,Normalizer.Form.NFC)
        val lower=word.lowercase(Locale.ROOT)
        val folded=TypingMemory.fold(word)
        if(folded.length !in 3..16 || folded.any { it !in 'a'..'z' } ||
            lower in frequencies || word.drop(1).any(Char::isUpperCase) || WordSuggestions.offensive(lower))return null

        val learned=memory.words.asSequence().filter { it.language=="vi" && it.count>=2 }.associate { it.word to it.count }
        val custom=personal.map { it.word.lowercase(Locale.ROOT) }.toSet()
        if(lower in learned || lower in custom)return null

        val variants=if(folded.length>=4)nearbyForms(folded) else setOf(folded)
        val context=contextScores(prior)
        val pairs=memory.pairs.asSequence().filter { it.language=="vi" && it.previous==prior.lastOrNull() && it.count>=2 }
            .associate { it.word to it.count }
        val candidates=(variants.flatMap { byPrefix[it].orEmpty() }+learned.keys+custom+context.keys+ pairs.keys)
            .distinctBy { it.lowercase(Locale.ROOT) }
        val scored=candidates.asSequence().mapNotNull { value ->
            val candidate=value.lowercase(Locale.ROOT)
            val shape=TypingMemory.fold(candidate)
            if(candidate==lower || shape !in variants || !candidate.all(Char::isLetter) ||
                (blockOffensive && WordSuggestions.offensive(candidate)))return@mapNotNull null
            if(folded!=lower && WordSuggestions.distance(lower,candidate,1)>1)return@mapNotNull null
            val frequency=frequencies[candidate] ?: if(candidate in context)5f else 0f
            val evidence=(learned[candidate]?.let { ln(1f+it)*2.3f } ?: 0f)+
                (pairs[candidate]?.let { 3f+ln(1f+it)*2.5f } ?: 0f)+(if(candidate in custom)8f else 0f)
            if(shape!=folded && candidate !in context && evidence<3f && frequency<6.5f)return@mapNotNull null
            val score=frequency+(context[candidate] ?: 0f)*.4f+evidence+if(shape==folded)1.7f else -.8f
            value to score
        }.sortedByDescending { it.second }.take(2).toList()
        val (best,score)=scored.firstOrNull() ?: return null
        if(score<7f || (scored.size==2 && score-scored[1].second<1.8f))return null
        return WordSuggestions.preserveCase(word,best)
    }

    private fun nearbyForms(word: String): Set<String> = buildSet {
        add(word)
        for(i in 0..word.length) {
            val left=word.substring(0,i)
            val right=word.substring(i)
            for(letter in 'a'..'z')add(left+letter+right)
            if(i==word.length)continue
            val suffix=word.substring(i+1)
            add(left+suffix)
            for(letter in adjacentLetters[word[i]].orEmpty())add(left+letter+suffix)
            if(i+1<word.length)add(left+word[i+1]+word[i]+word.substring(i+2))
        }
    }

    private fun contextScores(prior: List<String>): Map<String,Float> = buildMap {
        val keys=if(prior.isEmpty())listOf("^") else (prior.size downTo 1).map { prior.takeLast(it).joinToString(" ") }
        for((depth,key) in keys.withIndex()) {
            // A unique folded match helps with unaccented Vietnamese. Ambiguous folds do not guess a sense.
            val matches=continuations[key] ?: foldedContexts[TypingMemory.fold(key)]?.singleOrNull()?.let(continuations::get)
            matches.orEmpty().forEachIndexed { position, value ->
                val word=value.lowercase(Locale.ROOT)
                val score=(17f-depth*3f-position*2f).coerceAtLeast(0f)
                if(score>(get(word) ?: -1f))put(word,score)
            }
        }
    }

    private companion object {
        const val MAX_PREFIX=32
        const val PREFIX_LIMIT=18
        const val MAX_DISPLAY_LENGTH=52
        val adjacentLetters=buildMap<Char,String> {
            val rows=listOf("qwertyuiop","asdfghjkl","zxcvbnm")
            val offsets=listOf(0f,.25f,.75f)
            for((row,keys) in rows.withIndex())for((column,key) in keys.withIndex()) {
                val x=column+offsets[row]
                put(key,buildString {
                    for(otherRow in maxOf(0,row-1)..minOf(2,row+1)) {
                        for((otherColumn,other) in rows[otherRow].withIndex()) {
                            if(other!=key && kotlin.math.abs(otherColumn+offsets[otherRow]-x)<=1.05f)append(other)
                        }
                    }
                })
            }
        }
    }
}
