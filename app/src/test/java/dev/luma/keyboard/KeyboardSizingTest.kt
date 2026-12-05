package dev.luma.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import dev.luma.keyboard.engine.EditorPolicy
import dev.luma.keyboard.settings.*
import dev.luma.keyboard.ui.IosKeyboardView
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w320dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KeyboardSizingTest {
    private fun check(landscape: Boolean) {
        val context=RuntimeEnvironment.getApplication()
        for(big in listOf(false,true))for(hand in OneHand.entries) {
            val prefs=KeyboardPreferences(rowHeight=if(big)76 else 42,landscapeRowHeight=if(big)48 else 28,keyScale=if(big)115 else 70,verticalGap=if(big)12 else 2,oneHand=hand,options=TypingOptions(numberRow=true,systemFontSize=false,fontSize=140))
            val view=IosKeyboardView(context);view.updateState(prefs,EditorPolicy(1),false,false)
            val width=if(landscape)1280 else 640
            val limit=if(landscape)400 else 800
            view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(limit,View.MeasureSpec.AT_MOST))
            view.layout(0,0,view.measuredWidth,view.measuredHeight)
            val bitmap=Bitmap.createBitmap(width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(bitmap));bitmap.recycle()
            val nodes=(0..120).mapNotNull {view.accessibilityNodeProvider.createAccessibilityNodeInfo(it)}.filter {it.text!=null}.map {it.text.toString() to Rect().apply {it.getBoundsInScreen(this)}}
            assertTrue(nodes.any {it.first=="Hoàn tác"});assertTrue(nodes.any {it.first=="Nhập bằng giọng nói"})
            assertTrue(nodes.all {(_,b)->b.left>=0 && b.right<=width && b.top>=0 && b.bottom<=view.height})
            for(i in nodes.indices)for(j in i+1 until nodes.size)assertFalse("Overlapping ${nodes[i].first}/${nodes[j].first}",Rect.intersects(nodes[i].second,nodes[j].second))
        }
    }
    @Test fun portraitExtremesKeepAllKeysWithinAvailableHeight()=check(false)
    @Test @Config(qualifiers="w640dp-h320dp-land-xhdpi") fun landscapeExtremesKeepFooterAndLetterRows()=check(true)
    @Test fun independentSizesPersistAndClamp()=runBlocking {
        val store=SettingsStore(RuntimeEnvironment.getApplication())
        store.save(KeyboardPreferences(rowHeight=76,landscapeRowHeight=28,keyScale=70,verticalGap=12))
        var prefs=store.preferences.first();assertEquals(76,prefs.rowHeight);assertEquals(28,prefs.landscapeRowHeight);assertEquals(12,prefs.verticalGap)
        store.save(prefs.copy(rowHeight=999,landscapeRowHeight=-1,keyScale=999,verticalGap=999))
        prefs=store.preferences.first();assertEquals(76,prefs.rowHeight);assertEquals(28,prefs.landscapeRowHeight);assertEquals(115,prefs.keyScale);assertEquals(12,prefs.verticalGap)
        store.save(KeyboardPreferences())
    }
}
