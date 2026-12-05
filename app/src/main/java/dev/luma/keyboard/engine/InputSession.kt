package dev.luma.keyboard.engine

interface EditorPort {
    fun commit(text: String): Boolean
    fun compose(text: String): Boolean
    fun finish()
    fun beforeCursor(max: Int): String
    fun deletePrevious()
    fun moveCursor(direction: Int)
    fun enter()
    fun capsMode(): Boolean
    fun replaceBefore(expected: String,replacement: String): Boolean = false
    fun recomposeBefore(expected: String): Boolean = false
    /** Direct (no composing span) rewrite: only when the text before the cursor is exactly [expected]; false = editor unsuitable. */
    fun rewriteBefore(expected: String,replacement: String): Boolean = false
}

/** Editing stays on the current connection; reopening committed Vietnamese requires verified editor support. */
class InputSession(private val port: EditorPort) {
    val composer = VietnameseComposer()
    var language = InputLanguage.TELEX
        set(value) { finish(); field = value;mayReopen=true }
    var policy = EditorPolicy(1)
    var autoCap = true
    var doubleSpace = true
    var autoSpacePunctuation=false
    var deleteOfferedWord=true
    var composeWords=false
    /** Laban-style typing: the current word is committed directly and rewritten in place, so hosts draw no composing underline. */
    var directWrite=false
    var onCorrectionUndone: (String)->Unit={}
    var capsLock = false
    var shifted = false
    private var lastSpaceAt = 0L
    private var externalWord=""
    private var punctuationSpace=false
    private var correctionUndo: Pair<String,String>?=null
    private var mayReopen=true
    private var direct=false
    private var written=""
    private var directBlocked=false
    /** True while the current word lives in the editor as plain committed text instead of a composing region. */
    val directWord get()=direct
    var compositionText = ""
        private set

    fun reset(policy: EditorPolicy) {
        composer.clear(); externalWord="";compositionText = ""; this.policy = policy
        capsLock = false; shifted = false; lastSpaceAt = 0;punctuationSpace=false;correctionUndo=null
        mayReopen=true;direct=false;written="";directBlocked=false;refreshCaps()
    }
    /** Selection updates carry no composing span in direct mode, so check the editor text itself (robust to stale async updates). */
    // A selection after the word is browser inline autocomplete; text before the selection start must still be our word.
    // Raw (TYPE_NULL) editors often expose no text at all: an empty read is trusted there.
    fun directIntact(selectionStart: Int,selectionEnd: Int)=direct && selectionEnd>=selectionStart && port.beforeCursor(written.length).let { it==written || policy.raw && it.isEmpty() }
    /** Raw editors (terminals, games) get Telex only through direct key events: DEL + characters, never composing. */
    private fun canDirect()=(directWrite || policy.vietnameseInUrl) && !directBlocked &&
        (policy.compose || policy.raw || policy.vietnameseInUrl)
    private fun show(text: String): Boolean {
        if(!direct)return port.compose(text)
        if(port.rewriteBefore(written,text)) { written=text;return true }
        // Editor text no longer matches what we wrote (moved cursor, host edit, limited editor): stop direct writes here.
        directBlocked=true;direct=false;written="";return false
    }
    fun allowContextEdit(){mayReopen=true}
    fun refreshCaps() { if (!capsLock) shifted = autoCap && policy.smartTyping && port.capsMode() }
    fun shift(doubleTap: Boolean = false) {
        if (doubleTap) { capsLock = true; shifted = true } else { capsLock = false; shifted = !shifted }
    }
    private val urlMarks=".:/@?=&#_"
    /** Address bars: Telex for search words, but domains/paths stay exactly as typed ("google.com", not "gôgle.com"). */
    private fun urlLiteral(value: String): Boolean {
        if(value.length!=1)return false
        val c=value[0]
        if(c in urlMarks) {
            restoreForeign()
            finish();port.commit(value);refreshCaps();return true
        }
        if(c.isLetter() && composer.isEmpty && port.beforeCursor(64).takeLastWhile {!it.isWhitespace()}.any {it in urlMarks}) {
            port.commit(if(shifted)value.uppercase()else value);if(!capsLock)shifted=false;return true
        }
        return false
    }
    fun type(value: String, now: Long = 0L) {
        if (value == " ") { space(now); return }
        if(composer.isEmpty && externalWord.isEmpty() && mayReopen && value.length==1 && (value[0].isLetter() || language==InputLanguage.VNI && value[0].isDigit()))reopenVietnamese()
        correctionUndo=null
        if(punctuationSpace && value in listOf(".",",","!","?",":",";")) { if(port.beforeCursor(1)==" ")port.deletePrevious() }
        punctuationSpace=false
        if(externalWord.isNotEmpty()) {
            finish()
            if(value.any { it.isLetter() } && policy.smartTyping) port.commit(" ")
        }
        lastSpaceAt = 0
        if(policy.url && urlLiteral(value)) return
        val lettersOrVni = value.length == 1 && (value[0].isLetter() || (language == InputLanguage.VNI && value[0] in '0'..'9' && !composer.isEmpty))
        if (lettersOrVni && (policy.compose && (language.vietnamese || composeWords) || policy.vietnameseInUrl && (language.vietnamese || composeWords) || policy.raw && language.vietnamese && (direct || canDirect()))) {
            if (composer.length >= 64) finish()
            val char = if (shifted && value[0].isLetter()) value[0].uppercaseChar() else value[0]
            if(composer.isEmpty && canDirect()) { direct=true;written="" }
            val wasDirect=direct
            compositionText = composer.append(char, language)
            if (!show(compositionText)) {
                composer.clear(); compositionText = ""
                if(wasDirect && (policy.raw || policy.vietnameseInUrl)) port.commit(char.toString())
                else if(wasDirect) { compositionText=composer.append(char,language);if(!port.compose(compositionText)) { composer.clear(); compositionText = "" } }
            }
        } else {
            finish()
            port.commit(if (shifted && value.length == 1 && value[0].isLetter()) value.uppercase() else value)
            if(autoSpacePunctuation && policy.smartTyping && value in listOf(".",",","!","?",":",";")) { port.commit(" ");punctuationSpace=true }
        }
        if (!capsLock) shifted = false
        if (!value.any { it.isLetterOrDigit() }) refreshCaps()
    }
    private fun reopenVietnamese() {
        mayReopen=false
        if(!language.vietnamese || !policy.compose || policy.noLearning)return
        val before=port.beforeCursor(65)
        val token=before.takeLastWhile {!it.isWhitespace()}
        if(token.any {it in "@:/\\_"} || (token.contains('.') && token.all {it.code<128}))return
        val previous=before.takeLastWhile {it.isLetter() || Character.getType(it)==Character.NON_SPACING_MARK.toInt()}
        if(previous.isEmpty() || previous.length>64 || !composer.restore(previous,language))return
        if(canDirect()) { direct=true;written=previous;compositionText=previous;return }
        if(port.recomposeBefore(previous))compositionText=previous else composer.clear()
    }
    /** URL fields: a Telex result that is not a Vietnamese syllable ("gôgle", "facebôk") goes back to the keys typed. */
    private fun restoreForeign() {
        if(composer.isEmpty || composer.rawText==compositionText || VietnameseSpelling.valid(compositionText))return
        compositionText=composer.rawText;show(compositionText)
    }
    private fun space(now: Long) {
        if(policy.vietnameseInUrl)restoreForeign()
        finish()
        if(punctuationSpace) { punctuationSpace=false;return }
        if (doubleSpace && policy.smartTyping && now > 0 && lastSpaceAt > 0 && now - lastSpaceAt in 1..450) {
            val before = port.beforeCursor(4)
            if (before.length >= 2 && before.last() == ' ' && before[before.lastIndex - 1].isLetterOrDigit()) {
                port.deletePrevious(); port.commit(". "); lastSpaceAt = 0; refreshCaps(); return
            }
        }
        port.commit(" "); lastSpaceAt = now; refreshCaps()
    }
    fun delete() {
        lastSpaceAt = 0;punctuationSpace=false
        correctionUndo?.let { (expected,original) ->
            correctionUndo=null
            if(policy.smartTyping && port.replaceBefore(expected,original)) {
                mayReopen=true
                onCorrectionUndone(original)
                refreshCaps()
                return
            }
        }
        if(externalWord.isNotEmpty()) {
            externalWord=if(deleteOfferedWord)""else externalWord.substring(0,externalWord.offsetByCodePoints(externalWord.length,-1))
            compositionText=externalWord
            val wasDirect=direct
            if(!show(externalWord) && wasDirect) { externalWord="";compositionText="";port.deletePrevious() }
            if(externalWord.isEmpty())endWord()
        } else if (!composer.isEmpty) {
            val wasDirect=direct
            compositionText = composer.backspace(language)
            if (!show(compositionText)) { composer.clear(); compositionText = "";if(wasDirect)port.deletePrevious() }
            if (composer.isEmpty) endWord()
        } else {port.deletePrevious();mayReopen=true}
        refreshCaps()
    }
    private fun endWord() { if(!direct)port.finish();direct=false;written="" }
    fun finish() { if (!direct && (!composer.isEmpty || externalWord.isNotEmpty())) port.finish(); composer.clear(); externalWord="";compositionText = "";mayReopen=false;direct=false;written="" }
    /** Replaces the current word. A fresh offer composes unless [startDirect] (Latin glide); CJK and translation keep composing. */
    fun offerWord(text: String,startDirect: Boolean=false) {
        if(!composer.isEmpty)composer.clear()
        if(!direct && compositionText.isEmpty() && startDirect && canDirect()) { direct=true;written="" }
        val wasDirect=direct
        if(show(text) || wasDirect && port.compose(text)) { externalWord=text;compositionText=text }
        else { externalWord="";compositionText="" }
        if(text.isEmpty()) finish()
        if(!capsLock) shifted=false
    }

    /** Android replaces the composing range and inserts the separator with one editor operation. */
    fun acceptSuggestion(text: String): Boolean {
        val replacement="$text "
        val inserted=if(direct)port.rewriteBefore(written,replacement) else port.commit(replacement)
        if(!inserted)return false
        direct=false;written=""
        composer.clear()
        externalWord="";compositionText="";mayReopen=false
        lastSpaceAt=0;punctuationSpace=false;correctionUndo=null
        refreshCaps()
        return true
    }
    fun rememberCorrection(original: String,replacement: String) { correctionUndo=(replacement+" ") to original }
    fun selectionChanged() { finish();mayReopen=true; lastSpaceAt = 0;punctuationSpace=false;correctionUndo=null; refreshCaps() }
    fun move(direction: Int) { finish();mayReopen=true; lastSpaceAt = 0;punctuationSpace=false; port.moveCursor(direction); refreshCaps() }
    fun enter() { finish(); lastSpaceAt = 0;punctuationSpace=false; port.enter(); refreshCaps() }
    fun insertEmoji(emoji: String) { finish(); lastSpaceAt = 0;punctuationSpace=false; if (!policy.password && !policy.numeric) port.commit(emoji) }
    fun insertLiteral(text: String): Boolean {
        finish();lastSpaceAt=0;punctuationSpace=false
        val inserted=port.commit(text)
        if(!capsLock)shifted=false
        return inserted
    }
}
