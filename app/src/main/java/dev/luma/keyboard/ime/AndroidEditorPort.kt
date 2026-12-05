package dev.luma.keyboard.ime

import android.icu.text.BreakIterator
import android.os.Build
import android.view.inputmethod.ExtractedTextRequest
import android.text.TextUtils
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import dev.luma.keyboard.engine.EditorPolicy
import dev.luma.keyboard.engine.EditorPort
import java.util.Locale
import dev.luma.keyboard.diagnostics.ImePerformance

/** Adapter intentionally resolves the connection on every operation: never retain a previous editor. */
class AndroidEditorPort(
    private val connection: ()->InputConnection?,
    private val editor: ()->EditorInfo?,
    private val sendKey: (Int)->Unit,
    private val sendChar: (Char)->Unit,
    private val onEdit: ()->Unit={}
) : EditorPort {
    /** Keep an editor transaction local to one synchronous operation; never across a coroutine suspension. */
    fun <T> batchEdit(operation: ()->T): T {
        val ic=connection()
        val batched=ic?.beginBatchEdit()==true
        return try { operation() } finally { if(batched)ic?.endBatchEdit() }
    }
    private fun policy()=EditorPolicy(editor()?.inputType ?: 0,editor()?.imeOptions ?: 0)
    override fun commit(text: String): Boolean {
        if(policy().raw) { text.forEach(sendChar);return true }
        return (connection()?.commitText(text,1)==true).also {if(it)onEdit()}
    }
    override fun compose(text: String): Boolean {
        val tick=ImePerformance.beginKey()
        return try {(connection()?.setComposingText(text,1)==true).also {if(it)onEdit()}}finally {ImePerformance.endSection(3,tick)}
    }
    override fun finish() { connection()?.finishComposingText() }
    fun editAction(action: Int)=connection()?.performContextMenuAction(action)==true
    override fun beforeCursor(max: Int) = connection()?.getTextBeforeCursor(max,0)?.toString() ?: ""
    fun editContext(): Int? {
        val ic=connection() ?: return null
        val before=ic.getTextBeforeCursor(96,0)?.toString() ?: return null
        val after=ic.getTextAfterCursor(96,0)?.toString() ?: return null
        return (before+ic.getSelectedText(0)?.toString().orEmpty()+after).hashCode()
    }
    private val characters=BreakIterator.getCharacterInstance(Locale.ROOT)
    override fun deletePrevious() {
        val ic=connection() ?: return
        if(policy().raw || policy().password) { sendKey(KeyEvent.KEYCODE_DEL);return }
        val selected=ic.getSelectedText(0)
        if(!selected.isNullOrEmpty()) { if(ic.commitText("",1))onEdit();return }
        val before=ic.getTextBeforeCursor(128,0)?.toString()
        if(before.isNullOrEmpty()) { sendKey(KeyEvent.KEYCODE_DEL);return }
        characters.setText(before)
        val boundary=characters.preceding(before.length)
        val count=if(boundary==BreakIterator.DONE) Character.charCount(before.codePointBefore(before.length)) else before.length-boundary
        if(ic.deleteSurroundingText(count,0))onEdit()
    }
    override fun moveCursor(direction: Int) { sendKey(if(direction<0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT) }
    override fun enter() {
        val info=editor() ?: return
        val action=info.imeOptions and EditorInfo.IME_MASK_ACTION
        if(info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION==0 && action !in listOf(EditorInfo.IME_ACTION_NONE,EditorInfo.IME_ACTION_UNSPECIFIED)) {
            if(connection()?.performEditorAction(action)==true) return
        }
        if(policy().raw) sendKey(KeyEvent.KEYCODE_ENTER) else if(connection()?.commitText("\n",1)==true)onEdit()
    }
    override fun capsMode(): Boolean {
        val tick=ImePerformance.beginKey()
        return try {connection()?.getCursorCapsMode(TextUtils.CAP_MODE_SENTENCES)?.let {it!=0} ?: false}finally {ImePerformance.endSection(4,tick)}
    }
    override fun recomposeBefore(expected: String): Boolean {
        val p=policy()
        if(!p.compose || p.noLearning || expected.isEmpty() || expected.length>64)return false
        val ic=connection() ?: return false
        val nearby=if(Build.VERSION.SDK_INT>=31)ic.getSurroundingText(expected.length,0,0)else null
        val text: CharSequence;val start: Int;val end: Int;val offset: Int
        if(Build.VERSION.SDK_INT>=31 && nearby!=null && nearby.offset>=0) {
            text=nearby.text;start=nearby.selectionStart;end=nearby.selectionEnd;offset=nearby.offset
        }else {
            val extracted=ic.getExtractedText(ExtractedTextRequest().apply {hintMaxChars=expected.length+2;hintMaxLines=1},0) ?: return false
            if(extracted.partialStartOffset!=-1 || extracted.startOffset<0)return false
            text=extracted.text ?: return false;start=extracted.selectionStart;end=extracted.selectionEnd;offset=extracted.startOffset
        }
        if(start!=end || end<expected.length || end>text.length)return false
        if(text.subSequence(end-expected.length,end).toString()!=expected)return false
        val cursor=offset.toLong()+end
        if(cursor<expected.length || cursor>Int.MAX_VALUE)return false
        // Reuse the existing span; never delete text and hope the replacement succeeds.
        return ic.setComposingRegion(cursor.toInt()-expected.length,cursor.toInt())
    }
    override fun rewriteBefore(expected: String,replacement: String): Boolean {
        val p=policy()
        if(p.password || expected.length>64)return false
        if(p.raw)return rewriteRaw(expected,replacement)
        if(!p.compose && !p.vietnameseInUrl)return false
        val tick=ImePerformance.beginKey()
        try {
            val ic=connection() ?: return false
            if(expected.isEmpty()) {
                if(replacement.isEmpty())return true
                // Never let a stray composing region swallow the first direct letter.
                ic.finishComposingText();return ic.commitText(replacement,1).also {if(it)onEdit()}
            }
            if(ic.getTextBeforeCursor(expected.length,0)?.toString()!=expected)return false
            var keep=expected.commonPrefixWith(replacement).length
            if(keep>0 && Character.isHighSurrogate(expected[keep-1]))keep--
            val remove=expected.length-keep;val add=replacement.substring(keep)
            if(remove==0 && add.isEmpty())return true
            ic.beginBatchEdit()
            return try {
                ((remove==0 || ic.deleteSurroundingText(remove,0)) && (add.isEmpty() || ic.commitText(add,1))).also {if(it)onEdit()}
            } finally { ic.endBatchEdit() }
        } finally { ImePerformance.endSection(3,tick) }
    }
    /** TYPE_NULL editors only understand key events: send DEL per code point of the changed tail, then the new characters. */
    private fun rewriteRaw(expected: String,replacement: String): Boolean {
        if(replacement.any { Character.isSurrogate(it) })return false
        if(expected.isNotEmpty()) {
            // Many raw editors expose no text; when they do, it must match what we sent.
            val seen=connection()?.getTextBeforeCursor(expected.length,0)?.toString()
            if(!seen.isNullOrEmpty() && seen!=expected)return false
        }
        val keep=expected.commonPrefixWith(replacement).length.let { if(it>0 && Character.isHighSurrogate(expected[it-1])) it-1 else it }
        val tail=expected.substring(keep)
        repeat(tail.codePointCount(0,tail.length)) { sendKey(KeyEvent.KEYCODE_DEL) }
        replacement.substring(keep).forEach(sendChar)
        return true
    }
    override fun replaceBefore(expected: String,replacement: String): Boolean {
        val policy=policy()
        if(!policy.smartTyping && !policy.vietnameseInUrl)return false
        val ic=connection() ?: return false
        if(!ic.getSelectedText(0).isNullOrEmpty() || ic.getTextBeforeCursor(expected.length,0)?.toString()!=expected)return false
        ic.beginBatchEdit()
        return try {(ic.deleteSurroundingText(expected.length,0) && ic.commitText(replacement,1)).also {if(it)onEdit()}} finally { ic.endBatchEdit() }
    }
}
