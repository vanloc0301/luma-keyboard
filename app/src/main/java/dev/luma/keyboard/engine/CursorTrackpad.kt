package dev.luma.keyboard.engine

import android.icu.text.BreakIterator
import java.util.Locale
import kotlin.math.abs

/** User-perceived character navigation: Vietnamese combining marks, emoji ZWJ sequences, flags and surrogates move as one. */
object Graphemes {
    fun move(text: CharSequence,index: Int,steps: Int): Int {
        if(text.isEmpty())return 0
        val iterator=BreakIterator.getCharacterInstance(Locale.ROOT);iterator.setText(text.toString())
        var position=index.coerceIn(0,text.length)
        if(!iterator.isBoundary(position))position=if(steps<0)iterator.preceding(position).coerceAtLeast(0) else iterator.following(position).let {if(it==BreakIterator.DONE)text.length else it}
        repeat(abs(steps)) {
            val next=if(steps<0)iterator.preceding(position) else iterator.following(position)
            if(next==BreakIterator.DONE)return position
            position=next
        }
        return position
    }
}

/**
 * Converts horizontal finger travel into character steps. Slow movement is precise (one grapheme per [baseDp]);
 * faster movement is amplified up to [maxGain]x so a long paragraph can be crossed in one swipe.
 */
class TrackpadMotion(private val baseDp: Float=9f,private val maxGain: Float=4f) {
    private var remainder=0f
    /** @param dxDp signed travel since the previous event, in dp. @param dtMs time since the previous event. */
    fun steps(dxDp: Float,dtMs: Long): Int {
        val speed=abs(dxDp)/dtMs.coerceAtLeast(1)
        // 0.12 dp/ms ≈ slow deliberate drag (no gain); ≥0.6 dp/ms ≈ flick (full gain).
        val gain=1f+((speed-.12f)/.48f).coerceIn(0f,1f)*(maxGain-1f)
        remainder+=dxDp/baseDp*gain
        val whole=remainder.toInt();remainder-=whole
        return whole
    }
}

/**
 * Cursor model for one trackpad gesture over a snapshot of the editor text around the selection.
 * Text never changes during the gesture, so moves are computed locally and applied with setSelection.
 */
class TrackpadCursor(private val text: String,val base: Int,selectionStart: Int,selectionEnd: Int) {
    private val startRelative=(minOf(selectionStart,selectionEnd)-base).coerceIn(0,text.length)
    private var index=(maxOf(selectionStart,selectionEnd)-base).coerceIn(0,text.length)
    private var collapsing=selectionStart!=selectionEnd
    val position get()=base+index
    /** True when the cursor reached the end of the snapshot but the editor may have more text beyond it. */
    var atSnapshotEdge=false;private set
    fun move(steps: Int): Int {
        if(steps==0)return position
        if(collapsing){collapsing=false;if(steps<0)index=startRelative}
        index=Graphemes.move(text,index,steps)
        atSnapshotEdge=index==0 && base>0 || index==text.length
        return position
    }
}
