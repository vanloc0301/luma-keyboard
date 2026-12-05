package dev.luma.keyboard.ibbkey

import dev.luma.keyboard.engine.EditorPolicy
import dev.luma.keyboard.engine.FlickWord
import java.util.Locale

data class LearnedEmail(val address: String,val count: Int)
data class EmailCompletion(val prefix: String,val suffix: String)

object EmailCompletions {
    const val MAX_TOKEN=254
    const val MAX_SAVED=32
    private val domains=listOf("gmail.com","outlook.com","yahoo.com","hotmail.com","icloud.com","proton.me")
    private val local=Regex("[A-Za-z0-9_'+%-]+(?:\\.[A-Za-z0-9_'+%-]+)*")
    private val domain=Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)*\\.[A-Za-z]{2,63}")

    fun allowed(policy: EditorPolicy)=!policy.noLearning && (policy.smartTyping || policy.email)
    fun character(c: Char)=c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "@._'+%-"
    fun token(before: String)=before.takeLastWhile(::character)
    fun valid(value: String): Boolean =
        value.length<=MAX_TOKEN && value.count {it=='@'}==1 &&
            value.substringBefore('@').length<=64 && local.matches(value.substringBefore('@')) &&
            domain.matches(value.substringAfter('@'))

    fun suggest(prefix: String,saved: List<LearnedEmail>,emailField: Boolean): List<FlickWord> {
        if(prefix.length !in 1..MAX_TOKEN || prefix.count {it=='@'}>1)return emptyList()
        val hasAt='@' in prefix
        val typedDomain=if(hasAt)prefix.substringAfter('@') else ""
        val learned=saved.asSequence().filter {it.count>=2 && prefix.length>=3 &&
            it.address.length>prefix.length && it.address.startsWith(prefix,true)}
            .sortedByDescending {it.count}.take(2).mapNotNull {entry->
                offer(prefix,entry.address,entry.address,true)
            }.toList()
        if(!hasAt || !local.matches(prefix.substringBefore('@')))return learned
        if(!emailField && prefix.length<2)return learned
        val common=domains.asSequence().filter {it.startsWith(typedDomain,true) && it.length>typedDomain.length}.mapNotNull {name->
            offer(prefix,prefix.substringBefore('@')+"@"+name,"@$name",false)
        }
        return (learned.asSequence()+common).distinctBy {it.email?.suffix?.lowercase(Locale.ROOT)}
            .distinctBy(FlickWord::key).take(4).toList()
    }

    private fun offer(prefix: String,full: String,label: String,strong: Boolean): FlickWord? {
        val suffix=full.substring(prefix.length)
        val key=suffix.lowercase(Locale.ROOT).firstOrNull {it in 'a'..'z'} ?: return null
        return FlickWord(key,label,email=EmailCompletion(prefix,suffix),emphasized=strong)
    }
}
