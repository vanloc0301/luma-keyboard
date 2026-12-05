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
    var capsLock = false
    var shifted = false
    private var lastSpaceAt = 0L
    private var externalWord=""
    private var punctuationSpace=false
    private var correctionUndo: Pair<String,String>?=null
    private var mayReopen=true
    var compositionText = ""
        private set

    fun reset(policy: EditorPolicy) {
        composer.clear(); externalWord="";compositionText = ""; this.policy = policy
        capsLock = false; shifted = false; lastSpaceAt = 0;punctuationSpace=false;correctionUndo=null
        mayReopen=true;refreshCaps()
    }
    fun allowContextEdit(){mayReopen=true}
    fun refreshCaps() { if (!capsLock) shifted = autoCap && policy.smartTyping && port.capsMode() }
    fun shift(doubleTap: Boolean = false) {
        if (doubleTap) { capsLock = true; shifted = true } else { capsLock = false; shifted = !shifted }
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
        val lettersOrVni = value.length == 1 && (value[0].isLetter() || (language == InputLanguage.VNI && value[0] in '0'..'9' && !composer.isEmpty))
        if (lettersOrVni && policy.compose && (language.vietnamese || composeWords)) {
            if (composer.length >= 64) finish()
            val char = if (shifted && value[0].isLetter()) value[0].uppercaseChar() else value[0]
            compositionText = composer.append(char, language)
            if (!port.compose(compositionText)) { composer.clear(); compositionText = "" }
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
        if(port.recomposeBefore(previous))compositionText=previous else composer.clear()
    }
    private fun space(now: Long) {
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
        correctionUndo?.let { (expected,original) -> correctionUndo=null;if(policy.smartTyping && port.replaceBefore(expected,original)) { mayReopen=true;refreshCaps();return } }
        if(externalWord.isNotEmpty()) {
            externalWord=if(deleteOfferedWord)""else externalWord.substring(0,externalWord.offsetByCodePoints(externalWord.length,-1))
            compositionText=externalWord;port.compose(externalWord);if(externalWord.isEmpty())port.finish()
        } else if (!composer.isEmpty) {
            compositionText = composer.backspace(language)
            if (!port.compose(compositionText)) { composer.clear(); compositionText = "" }
            if (composer.isEmpty) port.finish()
        } else {port.deletePrevious();mayReopen=true}
        refreshCaps()
    }
    fun finish() { if (!composer.isEmpty || externalWord.isNotEmpty()) port.finish(); composer.clear(); externalWord="";compositionText = "";mayReopen=false }
    fun offerWord(text: String) {
        if(!composer.isEmpty)composer.clear()
        if(port.compose(text)) { externalWord=text;compositionText=text }
        if(text.isEmpty()) port.finish()
        if(!capsLock) shifted=false
    }

    /** Android replaces the composing range and inserts the separator with one editor operation. */
    fun acceptSuggestion(text: String): Boolean {
        if(!port.commit("$text "))return false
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
