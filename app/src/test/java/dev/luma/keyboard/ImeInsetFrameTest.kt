package dev.luma.keyboard

import android.graphics.Insets
import android.graphics.Rect
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import dev.luma.keyboard.ui.ImeInsetFrame
import dev.luma.keyboard.ui.IosKeyboardView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w360dp-h785dp-xxhdpi")
class ImeInsetFrameTest {
    @Test fun systemCaptionButtonsStayOutsideEveryKeyboardHitboxAndInsetsCanShrink() {
        val context=RuntimeEnvironment.getApplication()
        val frame=ImeInsetFrame(context);val keyboard=IosKeyboardView(context)
        frame.addView(keyboard,FrameLayout.LayoutParams(-1,-2))
        fun layout(caption: Int) {
            frame.dispatchApplyWindowInsets(WindowInsets.Builder().setInsets(WindowInsets.Type.navigationBars(),Insets.of(0,0,0,48)).setInsets(WindowInsets.Type.captionBar(),Insets.of(0,0,0,caption)).build())
            frame.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2354,View.MeasureSpec.AT_MOST))
            frame.layout(0,0,frame.measuredWidth,frame.measuredHeight)
        }
        layout(132)
        assertEquals(132,frame.paddingBottom)
        assertEquals(frame.height-132,keyboard.bottom)
        val nodes=(0..100).mapNotNull { keyboard.accessibilityNodeProvider.createAccessibilityNodeInfo(it) }
        assertTrue(nodes.any { it.text?.toString()=="Hoàn tác" })
        assertTrue(nodes.any { it.text?.toString()=="Nhập bằng giọng nói" })
        nodes.forEach { node -> val bounds=Rect();node.getBoundsInScreen(bounds);assertTrue(bounds.bottom<=frame.height-132) }
        val expanded=frame.height
        layout(0)
        assertEquals(48,frame.paddingBottom);assertEquals(expanded-84,frame.height)
    }
    @Test @Config(qualifiers="w785dp-h360dp-land-xxhdpi")
    fun landscapeIgnoresOnlyCameraInsetsAndKeepsSystemControls() {
        val frame=ImeInsetFrame(RuntimeEnvironment.getApplication())
        frame.dispatchApplyWindowInsets(WindowInsets.Builder()
            .setInsets(WindowInsets.Type.displayCutout(),Insets.of(96,0,0,0))
            .setInsets(WindowInsets.Type.navigationBars(),Insets.of(0,0,0,48))
            .setInsets(WindowInsets.Type.captionBar(),Insets.of(0,0,0,132)).build())
        assertEquals(0,frame.paddingLeft);assertEquals(0,frame.paddingRight);assertEquals(132,frame.paddingBottom)
        frame.dispatchApplyWindowInsets(WindowInsets.Builder()
            .setInsets(WindowInsets.Type.displayCutout(),Insets.of(0,0,96,0))
            .setInsets(WindowInsets.Type.navigationBars(),Insets.of(24,0,0,48)).build())
        assertEquals(24,frame.paddingLeft);assertEquals(0,frame.paddingRight);assertEquals(48,frame.paddingBottom)
    }
    @Test @Config(sdk=[29]) fun olderAndroidReservesItsNavigationInsets() {
        val frame=ImeInsetFrame(RuntimeEnvironment.getApplication())
        @Suppress("DEPRECATION")
        frame.dispatchApplyWindowInsets(WindowInsets.Builder().setSystemWindowInsets(Insets.of(0,0,0,72)).build())
        assertEquals(72,frame.paddingBottom)
    }
}
