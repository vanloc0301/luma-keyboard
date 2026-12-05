package dev.luma.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import dev.luma.keyboard.engine.EditorPolicy
import dev.luma.keyboard.engine.FlickWord
import dev.luma.keyboard.settings.KeyboardPreferences
import dev.luma.keyboard.settings.KeyboardTheme
import dev.luma.keyboard.settings.OneHand
import dev.luma.keyboard.ui.IosKeyboardView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h873dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KeyboardViewTest {
    private fun create(width: Int=786): IosKeyboardView {
        val c: Context=RuntimeEnvironment.getApplication()
        return IosKeyboardView(c).apply {
            updateState(KeyboardPreferences(options=dev.luma.keyboard.settings.TypingOptions(flickWords=false,topToolbar=false)),EditorPolicy(1),false,false)
            measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.AT_MOST))
            layout(0,0,measuredWidth,measuredHeight)
        }
    }
    private fun event(v: IosKeyboardView,action: Int,x: Float,y: Float) {
        val e=MotionEvent.obtain(1,1,action,x,y,0);v.onTouchEvent(e);e.recycle()
    }
    private fun center(view: IosKeyboardView,label: String): Pair<Float,Float> {
        for(id in 0..100) {
            val node=view.accessibilityNodeProvider.createAccessibilityNodeInfo(id) ?: continue
            if(node.text?.toString()==label) {
                val bounds=android.graphics.Rect();node.getBoundsInScreen(bounds)
                return bounds.exactCenterX() to bounds.exactCenterY()
            }
        }
        error("Missing key $label")
    }
    @Test @Config(sdk=[26]) @GraphicsMode(GraphicsMode.Mode.LEGACY)
    fun api26SoftwareRenderingKeepsTypingAndCandidateUpdates() {
        val view=create();val committed=mutableListOf<String>();view.onKey={committed.add(it)}
        view.setCandidates(listOf("xin","chào","bạn"))
        val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val (x,y)=center(view,"q")
        event(view,MotionEvent.ACTION_DOWN,x,y);view.draw(Canvas(bitmap))
        event(view,MotionEvent.ACTION_UP,x,y)
        assertEquals(listOf("q"),committed)
        view.updateState(view.preferences.copy(theme=KeyboardTheme.DARK),view.policy,true,true)
        view.draw(Canvas(bitmap))
        bitmap.recycle()
    }
    @Test fun tapCommitsExactlyOnceAndCancelDoesNotCommit() {
        val view=create();val keys=mutableListOf<String>();view.onKey={keys.add(it)}
        val (x,y)=center(view,"q")
        event(view,MotionEvent.ACTION_DOWN,x,y);assertTrue(keys.isEmpty())
        event(view,MotionEvent.ACTION_UP,x,y);assertEquals(listOf("q"),keys)
        event(view,MotionEvent.ACTION_DOWN,x,y);event(view,MotionEvent.ACTION_CANCEL,x,y)
        assertEquals(listOf("q"),keys)
    }
    @Test fun spaceLongPressEntersCursorModeWithoutInsertingSpace() {
        val view=create();val keys=mutableListOf<String>();view.onKey={keys.add(it)}
        val (x,y)=center(view,"Dấu cách. Giữ để di chuyển con trỏ")
        event(view,MotionEvent.ACTION_DOWN,x,y)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(430))
        event(view,MotionEvent.ACTION_MOVE,x+60,y);event(view,MotionEvent.ACTION_UP,x+60,y)
        assertTrue(keys.contains("CURSOR_START"));assertTrue(keys.any { it.startsWith("CURSOR:") });assertFalse(keys.contains("SPACE"))
    }
    @Test fun slidingOnSpaceEntersTrackpadImmediatelyAndEndsOnRelease() {
        val view=create();val keys=mutableListOf<String>();view.onKey={keys.add(it)}
        val (x,y)=center(view,"Dấu cách. Giữ để di chuyển con trỏ")
        event(view,MotionEvent.ACTION_DOWN,x,y)
        event(view,MotionEvent.ACTION_MOVE,x+40,y);event(view,MotionEvent.ACTION_MOVE,x+120,y)
        event(view,MotionEvent.ACTION_MOVE,x-60,y);event(view,MotionEvent.ACTION_UP,x-60,y)
        assertEquals("CURSOR_START",keys.first());assertEquals("CURSOR_END",keys.last());assertFalse(keys.contains("SPACE"))
        val moves=keys.filter { it.startsWith("CURSOR:") }.map { it.substringAfter(':').toInt() }
        assertTrue(moves.any { it>0 });assertTrue(moves.any { it<0 })
        keys.clear();event(view,MotionEvent.ACTION_DOWN,x,y);event(view,MotionEvent.ACTION_UP,x,y);assertEquals(listOf("SPACE"),keys)
    }
    @Test fun holdDeleteRepeatsAndStopsAfterRelease() {
        val view=create();val keys=mutableListOf<String>();view.onKey={keys.add(it)}
        val (x,y)=center(view,"Xóa")
        event(view,MotionEvent.ACTION_DOWN,x,y)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        event(view,MotionEvent.ACTION_UP,x,y)
        val count=keys.count { it=="DELETE" };assertTrue(count>=3)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
        assertEquals(count,keys.count { it=="DELETE" })
    }
    @Test fun passwordLongPressNeverShowsAlternateGlyph() {
        val view=create();view.updateState(KeyboardPreferences(),EditorPolicy(0x81),false,false)
        val keys=mutableListOf<String>();view.onKey={keys.add(it)}
        val (x,y)=center(view,"a")
        event(view,MotionEvent.ACTION_DOWN,x,y)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        event(view,MotionEvent.ACTION_UP,x,y)
        assertEquals(listOf("a"),keys)
    }
    @Test fun overlappingThumbsKeepDownOrderWhenReleasedInReverse() {
        val view=create();val keys=mutableListOf<String>();view.onKey={keys.add(it)}
        val (qx,qy)=center(view,"q");val (wx,wy)=center(view,"w")
        event(view,MotionEvent.ACTION_DOWN,qx,qy)
        fun multi(action: Int) {
            val props=arrayOf(MotionEvent.PointerProperties().apply { id=0;toolType=MotionEvent.TOOL_TYPE_FINGER },MotionEvent.PointerProperties().apply { id=1;toolType=MotionEvent.TOOL_TYPE_FINGER })
            val coords=arrayOf(MotionEvent.PointerCoords().apply { x=qx;y=qy;pressure=1f;size=1f },MotionEvent.PointerCoords().apply { x=wx;y=wy;pressure=1f;size=1f })
            val e=MotionEvent.obtain(1,2,action,2,props,coords,0,0,1f,1f,0,0,0,0);view.onTouchEvent(e);e.recycle()
        }
        multi(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
        multi(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
        event(view,MotionEvent.ACTION_UP,qx,qy)
        assertEquals(listOf("q","w"),keys)
    }
    @Test fun renderBothThemesAndOneHandFromRealView() {
        val view=create()
        val dir=File("build/test-screenshots").apply { mkdirs() }
        for((name,p) in listOf("keyboard-light" to KeyboardPreferences(theme=KeyboardTheme.LIGHT),"keyboard-dark" to KeyboardPreferences(theme=KeyboardTheme.DARK),"keyboard-one-hand" to KeyboardPreferences(oneHand=OneHand.RIGHT))) {
            view.updateState(p,EditorPolicy(1),false,false)
            val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File(dir,"$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            assertTrue(bitmap.getPixel(0,0)!=0)
            bitmap.recycle()
        }
    }
    @Test @Config(qualifiers="w375dp-h812dp-xhdpi") fun smallPhoneKeysRemainInsideView() {
        val view=create(750)
        val provider=view.accessibilityNodeProvider
        for(i in 0 until 35) {
            val node=provider.createAccessibilityNodeInfo(i) ?: continue
            val bounds=android.graphics.Rect();node.getBoundsInScreen(bounds)
            assertTrue(bounds.left>=0);assertTrue(bounds.right<=view.width)
        }
    }
    @Test @Config(qualifiers="w873dp-h393dp-land-xhdpi") fun landscapeRendersAtCompactHeight() {
        val view=create(1746)
        val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap));assertTrue(view.height<600)
        File("build/test-screenshots/keyboard-landscape.png").apply { parentFile?.mkdirs() }
            .outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        bitmap.recycle()
    }
    @Test fun directToolsRemainVisibleWhenLatinCandidatesAreAvailable() {
        val view=create();val keys=mutableListOf<String>();view.onKey={keys.add(it)}
        fun labels()=(0..100).mapNotNull { view.accessibilityNodeProvider.createAccessibilityNodeInfo(it)?.text?.toString() }
        view.updateState(KeyboardPreferences(options=dev.luma.keyboard.settings.TypingOptions(clipboardEnabled=true)),EditorPolicy(1),false,false)
        view.setCandidates(listOf("là","và","có"))
        assertTrue("Dịch văn bản" in labels());assertTrue("Bảng nhớ tạm" in labels());assertFalse("là" in labels())
        val (x,y)=center(view,"Dịch văn bản");event(view,MotionEvent.ACTION_DOWN,x,y);event(view,MotionEvent.ACTION_UP,x,y)
        assertEquals(listOf("TRANSLATE"),keys)
    }
    @Test fun hanziHandwritingIsOnlyAvailableInChineseTextFields() {
        val view=create()
        fun labels()=(0..100).mapNotNull { view.accessibilityNodeProvider.createAccessibilityNodeInfo(it)?.text?.toString() }
        for(language in dev.luma.keyboard.engine.InputLanguage.entries) {
            view.updateState(KeyboardPreferences(language=language,options=dev.luma.keyboard.settings.TypingOptions(suggestionStrip=false)),EditorPolicy(1),false,false)
            assertEquals(language.name,language==dev.luma.keyboard.engine.InputLanguage.CHINESE_PINYIN,"Viết tay chữ Hán" in labels())
        }
        view.updateState(KeyboardPreferences(language=dev.luma.keyboard.engine.InputLanguage.CHINESE_PINYIN),EditorPolicy(0x81),false,false)
        assertFalse("Viết tay chữ Hán" in labels())
    }
    @Test @Config(qualifiers="w873dp-h393dp-land-xhdpi") fun landscapeCentersBothOneHandPreferencesAndKeepsAllKeysInside() {
        val view=create(1746)
        for(side in OneHand.entries) {
            view.updateState(KeyboardPreferences(oneHand=side),EditorPolicy(1),false,false)
            view.measure(View.MeasureSpec.makeMeasureSpec(1746,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(786,View.MeasureSpec.AT_MOST))
            view.layout(0,0,view.measuredWidth,view.measuredHeight)
            assertTrue("Leave space for the editor",view.height<=420)
            val nodes=(0..100).mapNotNull { view.accessibilityNodeProvider.createAccessibilityNodeInfo(it)?.let { n -> (n.text?.toString() ?: "") to android.graphics.Rect().also { n.getBoundsInScreen(it) } } }
            val bounds=nodes.map { it.second }
            assertTrue(bounds.all { it.left>=0 && it.right<=view.width && it.top>=0 && it.bottom<=view.height })
            val board=nodes.filter { it.first.length==1 }.map { it.second }
            val left=board.minOf { it.left };val right=board.maxOf { it.right }
            assertTrue("Centered in landscape",kotlin.math.abs(left-(view.width-right))<=2)
            assertTrue("iPhone-style side margins",left>view.width*.08f)
            val globe=nodes.first { it.first=="Đổi ngôn ngữ" }.second;val space=nodes.first { it.first.startsWith("dấu cách") || it.first=="Dấu cách. Giữ để di chuyển con trỏ" }.second
            assertTrue("Globe sits in the left margin, level with the space row",kotlin.math.abs(globe.centerY()-space.centerY())<=2 && globe.right<=left)
        }
    }
    @Test fun glideProducesOneStrokeWithoutCommittingCrossedLettersAndPasswordRejectsIt() {
        val view=create();val keys=mutableListOf<String>();val strokes=mutableListOf<List<dev.luma.keyboard.engine.StrokePoint>>()
        view.onKey={keys.add(it)};view.onGlide={strokes.add(it)}
        fun gesture() {
            val (hx,hy)=center(view,"h");val (ex,ey)=center(view,"e");val (lx,ly)=center(view,"l");val (ox,oy)=center(view,"o")
            event(view,MotionEvent.ACTION_DOWN,hx,hy)
            event(view,MotionEvent.ACTION_MOVE,ex,ey);event(view,MotionEvent.ACTION_MOVE,lx,ly);event(view,MotionEvent.ACTION_MOVE,ox,oy)
            event(view,MotionEvent.ACTION_UP,ox,oy)
        }
        gesture();assertEquals(1,strokes.size);assertTrue(keys.isEmpty())
        view.updateState(KeyboardPreferences(),EditorPolicy(0x81),false,false)
        gesture();assertEquals(1,strokes.size)
    }
    @Test fun upwardWordFlickKeepsTapAndDownwardSymbolAndRejectsStalePrediction() {
        val view=create()
        view.updateState(view.preferences.copy(options=view.preferences.options.copy(flickWords=true,flickSymbols=true)),view.policy,false,false)
        val suggestion=FlickWord('t',"tôi")
        val words=mutableListOf<FlickWord>()
        val keys=mutableListOf<String>()
        view.onFlickWord={words+=it;true}
        view.onKey={keys+=it}
        view.setFlickWords(listOf(suggestion))
        val (x,y)=center(view,"t")
        event(view,MotionEvent.ACTION_DOWN,x,y);event(view,MotionEvent.ACTION_UP,x,y)
        event(view,MotionEvent.ACTION_DOWN,x,y);event(view,MotionEvent.ACTION_UP,x,y-60)
        event(view,MotionEvent.ACTION_DOWN,x,y);event(view,MotionEvent.ACTION_MOVE,x,y+65);event(view,MotionEvent.ACTION_UP,x,y+65)
        event(view,MotionEvent.ACTION_DOWN,x,y);event(view,MotionEvent.ACTION_MOVE,x,y-60)
        view.setFlickWords(listOf(FlickWord('t',"thôi")))
        event(view,MotionEvent.ACTION_UP,x,y-65)
        assertEquals(listOf(suggestion),words)
        assertEquals(listOf("t","LITERAL:"+dev.luma.keyboard.ui.KeyboardLayout.symbolFor("t")),keys)
    }
    @Test fun wordFlickCancelsOnReturnAndIsUnavailableInPrivateEditor() {
        val view=create()
        val prefs=view.preferences.copy(options=view.preferences.options.copy(flickWords=true))
        view.updateState(prefs,view.policy,false,false)
        view.setFlickWords(listOf(FlickWord('t',"tôi")))
        val words=mutableListOf<FlickWord>()
        val keys=mutableListOf<String>()
        view.onFlickWord={words+=it;true};view.onKey={keys+=it}
        val (x,y)=center(view,"t")
        event(view,MotionEvent.ACTION_DOWN,x,y)
        event(view,MotionEvent.ACTION_MOVE,x,y-60)
        event(view,MotionEvent.ACTION_UP,x,y)
        assertTrue(words.isEmpty() && keys.isEmpty())
        view.updateState(prefs,EditorPolicy(1,0x1000000),false,false)
        val (privateX,privateY)=center(view,"t")
        event(view,MotionEvent.ACTION_DOWN,privateX,privateY)
        event(view,MotionEvent.ACTION_UP,privateX,privateY-60)
        assertTrue(words.isEmpty());assertEquals(listOf("t"),keys)
    }
    @Test fun graphiteUsesCompactRaisedKeysWithWorkingTapAndFlickTargets() {
        val view=create()
        val plainSurface=view.surfaceColor
        val plainHeight=view.height
        val initial=view.preferences
        val (plainX,plainY)=center(view,"t")
        view.updateState(initial.copy(theme=KeyboardTheme.GRAPHITE,options=initial.options.copy(flickWords=true)),view.policy,false,false)
        view.measure(View.MeasureSpec.makeMeasureSpec(view.width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.AT_MOST))
        view.layout(0,0,view.measuredWidth,view.measuredHeight)
        val (x,y)=center(view,"t")
        assertNotEquals(plainSurface,view.surfaceColor)
        assertEquals(plainX,x)
        assertTrue(y<plainY)
        assertTrue(view.height<plainHeight)
        fun keyHeight(label: String): Int = (0..100).asSequence().mapNotNull(view.accessibilityNodeProvider::createAccessibilityNodeInfo)
            .first { it.text?.toString()==label }.let { node -> android.graphics.Rect().also(node::getBoundsInScreen).height() }
        val space="Dấu cách. Giữ để di chuyển con trỏ"
        assertTrue(keyHeight(space)>keyHeight("t"))
        assertEquals(keyHeight(space),keyHeight("Xuống dòng"))
        fun assertCompactDifference() = assertEquals(keyHeight("t")*1.025f,keyHeight(space).toFloat(),1.1f)
        assertCompactDifference()
        val graphite=view.preferences
        view.updateState(graphite.copy(rowHeight=76),view.policy,false,false)
        view.measure(View.MeasureSpec.makeMeasureSpec(view.width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.AT_MOST))
        view.layout(0,0,view.measuredWidth,view.measuredHeight)
        assertCompactDifference()
        view.updateState(graphite,view.policy,false,false)
        view.measure(View.MeasureSpec.makeMeasureSpec(view.width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.AT_MOST))
        view.layout(0,0,view.measuredWidth,view.measuredHeight)
        val word=FlickWord('t',"tối nay")
        view.setFlickWords(listOf(word))
        val picked=mutableListOf<FlickWord>()
        val typed=mutableListOf<String>()
        view.onKey={typed.add(it)}
        view.onFlickWord={picked.add(it);true}
        val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap)
        view.draw(canvas)
        assertEquals(view.surfaceColor,bitmap.getPixel(0,0))
        val sampleX=x.toInt()-22
        val sampleY=y.toInt()+19
        val face=bitmap.getPixel(sampleX,sampleY)
        val (nextX,_)=center(view,"y")
        assertNotEquals(view.surfaceColor,face)
        assertEquals(view.surfaceColor,bitmap.getPixel(((x+nextX)/2).toInt(),sampleY))
        fun iconBounds(label: String,halfWidth: Int): android.graphics.Rect {
            val (cx,cy)=center(view,label)
            val bounds=android.graphics.Rect()
            for(column in (cx-halfWidth).toInt()..(cx+halfWidth).toInt())for(row in (cy-18).toInt()..(cy+18).toInt()) {
                if(Color.red(bitmap.getPixel(column,row))>160)bounds.union(column,row,column+1,row+1)
            }
            return bounds
        }
        val spaceBounds=iconBounds(space,70)
        assertTrue(spaceBounds.width()>110 && spaceBounds.height()<12)
        val enterBounds=iconBounds("Xuống dòng",60)
        assertTrue(enterBounds.width()>58 && enterBounds.height() in 24..30)
        for(label in listOf("Chữ hoa","Xóa")) {
            val bounds=iconBounds(label,26)
            assertTrue(bounds.height()>=23 && bounds.width()>bounds.height()*1.35f)
        }
        val (shiftX,shiftY)=center(view,"Chữ hoa")
        assertTrue(Color.red(bitmap.getPixel(shiftX.toInt(),shiftY.toInt()))>160)
        val (deleteX,deleteY)=center(view,"Xóa")
        assertTrue(Color.red(bitmap.getPixel(deleteX.toInt()+13,deleteY.toInt()))>160)
        assertTrue(Color.red(bitmap.getPixel(deleteX.toInt()+4,deleteY.toInt()))<60)
        val (emojiX,emojiY)=center(view,"Emoji")
        assertTrue(Color.red(bitmap.getPixel(emojiX.toInt(),emojiY.toInt()))>160)
        event(view,MotionEvent.ACTION_DOWN,x,y)
        view.draw(canvas)
        assertTrue(Color.red(bitmap.getPixel(sampleX,sampleY))>Color.red(face))
        event(view,MotionEvent.ACTION_UP,x,y)
        assertEquals(listOf("t"),typed)
        event(view,MotionEvent.ACTION_DOWN,x,y)
        event(view,MotionEvent.ACTION_MOVE,x,y-35)
        view.draw(canvas)
        event(view,MotionEvent.ACTION_UP,x,y-65)
        view.draw(canvas)
        assertEquals(listOf(word),picked)
        for(label in listOf(space,"Xuống dòng")) {
            val (keyX,keyY)=center(view,label)
            event(view,MotionEvent.ACTION_DOWN,keyX,keyY)
            event(view,MotionEvent.ACTION_UP,keyX,keyY)
        }
        assertEquals(listOf("t","SPACE","RETURN"),typed)
        bitmap.recycle()
    }
    @Test fun graphiteShowsTypedPrefixBrighterThanTheRemainderUntilLift() {
        val view=create()
        val initial=view.preferences
        view.updateState(initial.copy(theme=KeyboardTheme.GRAPHITE,options=initial.options.copy(flickWords=true)),view.policy,false,false)
        val (x,y)=center(view,"r")
        val words=listOf(FlickWord('r',"there"))
        val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap)
        val bright=0xfff3f4f6.toInt()
        val dim=0xffa7a9af.toInt()
        fun count(color: Int): Int = (0 until (y-12).toInt()).sumOf { row ->
            ((x-70).toInt()..(x+70).toInt()).count { column -> bitmap.getPixel(column,row)==color }
        }
        view.setFlickWords(words)
        view.draw(canvas)
        val untyped=count(dim)
        assertTrue(untyped>0)
        assertEquals(0,count(bright))
        view.setFlickWords(words,"th")
        view.draw(canvas)
        val typed=count(bright)
        assertTrue(typed>0)
        assertTrue(count(dim) in 1 until untyped)
        event(view,MotionEvent.ACTION_DOWN,x,y)
        event(view,MotionEvent.ACTION_MOVE,x,y-54)
        view.draw(canvas)
        assertTrue(count(bright)>typed)
        assertEquals(0,count(dim))
        event(view,MotionEvent.ACTION_CANCEL,x,y-54)
        bitmap.recycle()
    }
    @Test fun toolbarOrdersUndoRedoBeforeCopyPasteAndUpdatesAccessibilityState() {
        val view=create(640)
        val prefs=view.preferences.copy(oneHand=OneHand.RIGHT,options=view.preferences.options.copy(topToolbar=true,clipboardEnabled=true))
        view.updateState(prefs,EditorPolicy(1),false,false)
        view.setCandidates(listOf("chào"))
        val buttons=listOf("Hoàn tác","Làm lại","Sao chép","Dán","Dịch văn bản","Bảng nhớ tạm","Nhập bằng giọng nói")
        val locations=buttons.map { center(view,it) }
        assertTrue(locations.zipWithNext().all { (left,right) -> left.first<right.first && left.second==right.second })
        assertFalse((0..100).any { view.accessibilityNodeProvider.createAccessibilityNodeInfo(it)?.text=="chào" })
        assertTrue(center(view,"Emoji").second>locations.first().second)
        val events=mutableListOf<String>();view.onKey={events+=it}
        fun tap(label: String) {
            val (x,y)=center(view,label)
            event(view,MotionEvent.ACTION_DOWN,x,y);event(view,MotionEvent.ACTION_UP,x,y)
        }
        view.setEditingState(true,false,false)
        tap("Sao chép");tap("Dán")
        assertTrue(events.isEmpty())
        view.setEditingState(true,true,true)
        tap("Sao chép");tap("Dán")
        assertEquals(listOf("EDIT_COPY","EDIT_PASTE"),events)
        val (sx,sy)=center(view,"Dấu cách. Giữ để di chuyển con trỏ")
        event(view,MotionEvent.ACTION_DOWN,sx,sy);event(view,MotionEvent.ACTION_UP,sx+90,sy)
        assertEquals("LANG",events.last())
        view.updateState(prefs.copy(theme=KeyboardTheme.GRAPHITE),EditorPolicy(1),false,false)
        assertTrue(center(view,"Hoàn tác").second<locations.first().second)
        view.updateState(prefs.copy(options=prefs.options.copy(clipboardEnabled=false,translationToolbar=false)),EditorPolicy(1),false,false)
        val hidden=setOf("Bảng nhớ tạm","Dịch văn bản")
        assertFalse((0..100).any {view.accessibilityNodeProvider.createAccessibilityNodeInfo(it)?.text?.toString() in hidden})
        tap("Sao chép")
        assertEquals("EDIT_COPY",events.last())
        view.updateState(prefs,EditorPolicy(1,0x1000000),false,false)
        assertFalse((0..100).any { view.accessibilityNodeProvider.createAccessibilityNodeInfo(it)?.text=="Sao chép" })
    }
    @Test fun fullPhraseKeepsItsAnchorWhenAdjacentLowerRankedLabelWouldOverlap() {
        val view=create(590)
        val prefs=view.preferences.copy(options=view.preferences.options.copy(flickWords=true,suggestWords=false))
        view.updateState(prefs,EditorPolicy(1),false,false)
        view.setFlickWords(listOf(FlickWord('d',"đường về nhà"),FlickWord('f',"feedback"),FlickWord('p',"phải")))
        fun actions(label: String)=(0..100).mapNotNull { view.accessibilityNodeProvider.createAccessibilityNodeInfo(it) }
            .first { it.text==label }.actionList.map { it.label?.toString() }
        assertTrue("Nhập đường về nhà" in actions("d"))
        assertFalse("Nhập feedback" in actions("f"))
        assertTrue("Nhập phải" in actions("p"))
        val image=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image));image.recycle()
    }
    @Test fun wordStripStaysHiddenWithFlickOffAndCjkCandidatesStillAppear() {
        val view=create()
        val editor=EditorPolicy(1)
        val prefs=view.preferences.copy(options=dev.luma.keyboard.settings.TypingOptions())
        fun has(label: String)=(0..100).any { view.accessibilityNodeProvider.createAccessibilityNodeInfo(it)?.text==label }
        view.setCandidates(listOf("câu gợi ý"))
        view.updateState(prefs,editor,false,false)
        assertFalse(has("câu gợi ý"))
        view.updateState(prefs.copy(language=dev.luma.keyboard.engine.InputLanguage.ENGLISH),editor,false,false)
        assertFalse(has("câu gợi ý"))
        view.updateState(prefs.copy(options=prefs.options.copy(flickWords=false)),editor,false,false)
        assertFalse(has("câu gợi ý"))
        view.updateState(prefs.copy(language=dev.luma.keyboard.engine.InputLanguage.CHINESE_PINYIN),editor,false,false)
        assertTrue(has("câu gợi ý"))
    }
    @Test fun headerSwipeDismissesWithoutClickingAndLetterSwipeStillInputsASymbol() {
        val view=create()
        val options=dev.luma.keyboard.settings.TypingOptions(topToolbar=true,symbolHints=true)
        fun configure(value: dev.luma.keyboard.settings.TypingOptions) =
            view.updateState(view.preferences.copy(options=value),EditorPolicy(1),false,false)
        configure(options)
        var dismissals=0
        val events=mutableListOf<String>()
        view.onDismissRequested={dismissals++};view.onKey={events+=it}
        view.setEditingState(true,true,true)
        fun drag(x: Float,y: Float,dx: Float,dy: Float) {
            event(view,MotionEvent.ACTION_DOWN,x,y)
            event(view,MotionEvent.ACTION_MOVE,x+dx/2,y+dy/2)
            event(view,MotionEvent.ACTION_UP,x+dx,y+dy)
        }
        val (undoX,undoY)=center(view,"Hoàn tác")
        drag(undoX,undoY,0f,90f)
        assertEquals(1,dismissals);assertTrue(events.isEmpty())
        drag(undoX,undoY,90f,85f)
        assertEquals(1,dismissals);assertTrue(events.isEmpty())
        val (qX,qY)=center(view,"q")
        drag(qX,qY,0f,90f)
        assertEquals(1,dismissals);assertEquals(listOf("LITERAL:1"),events)
        configure(options.copy(swipeToDismiss=false))
        drag(undoX,undoY,0f,90f)
        assertEquals(1,dismissals)
        configure(options.copy(topToolbar=false))
        drag(view.width/2f,5f,0f,90f)
        assertEquals(2,dismissals)
    }
    @Test fun hintedSymbolsWorkWithTapHoldDownwardSwipeAndExplicitShift() {
        val view=create()
        val prefs=view.preferences.copy(options=view.preferences.options.copy(topToolbar=true,symbolHints=true))
        view.updateState(prefs,EditorPolicy(1),true,false,secondarySymbols=false)
        val keys=mutableListOf<String>();view.onKey={keys+=it}
        val (tx,ty)=center(view,"t")
        event(view,MotionEvent.ACTION_DOWN,tx,ty);event(view,MotionEvent.ACTION_UP,tx,ty+60)
        view.updateState(prefs,EditorPolicy(1),true,false,secondarySymbols=true)
        event(view,MotionEvent.ACTION_DOWN,tx,ty);event(view,MotionEvent.ACTION_UP,tx,ty+60)
        val (dotX,dotY)=center(view,".")
        event(view,MotionEvent.ACTION_DOWN,dotX,dotY);event(view,MotionEvent.ACTION_UP,dotX,dotY)
        event(view,MotionEvent.ACTION_DOWN,dotX,dotY)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(450))
        event(view,MotionEvent.ACTION_UP,dotX,dotY)
        assertEquals(listOf("LITERAL:5","LITERAL:#",".","LITERAL:,"),keys)
    }
    @Test fun numberPageResizesWhenCjkChoicesDisappearAndNewEditorStartsWithLetters() {
        val view=create()
        view.updateState(view.preferences.copy(language=dev.luma.keyboard.engine.InputLanguage.CHINESE_PINYIN),EditorPolicy(1),false,false)
        view.measure(View.MeasureSpec.makeMeasureSpec(786,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.AT_MOST))
        view.layout(0,0,view.measuredWidth,view.measuredHeight)
        val originalHeight=view.height
        val (x,y)=center(view,"?123");event(view,MotionEvent.ACTION_DOWN,x,y);event(view,MotionEvent.ACTION_UP,x,y)
        assertTrue(view.isLayoutRequested)
        view.measure(View.MeasureSpec.makeMeasureSpec(786,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.AT_MOST))
        view.layout(0,0,view.measuredWidth,view.measuredHeight)
        assertTrue(view.height<originalHeight)
        val emitted=mutableListOf<String>();view.onKey={emitted.add(it)}
        val (sixX,sixY)=center(view,"6");event(view,MotionEvent.ACTION_DOWN,sixX,sixY);event(view,MotionEvent.ACTION_UP,sixX,sixY)
        assertEquals(listOf("6"),emitted)
        view.resetTouchState();assertEquals(dev.luma.keyboard.ui.LayoutMode.LETTERS,view.mode)
    }
    @Test fun emojiSearchHasLargeTopTargetKeepsQueryOutOfEditorAndClosesToGrid() {
        val view=create();view.repository=dev.luma.keyboard.emoji.EmojiRepository.load(RuntimeEnvironment.getApplication())
        view.setCandidates(listOf("stale suggestion"))
        val emitted=mutableListOf<String>();view.onKey={emitted.add(it)}
        fun tap(label: String) { val (x,y)=center(view,label);event(view,MotionEvent.ACTION_DOWN,x,y);event(view,MotionEvent.ACTION_UP,x,y) }
        fun layout() { view.measure(View.MeasureSpec.makeMeasureSpec(786,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1400,View.MeasureSpec.AT_MOST));view.layout(0,0,view.measuredWidth,view.measuredHeight) }
        tap("Emoji");layout();tap("Tìm emoji");layout()
        val labels=(0..100).mapNotNull { view.accessibilityNodeProvider.createAccessibilityNodeInfo(it)?.text?.toString() }
        assertFalse(labels.contains("stale suggestion"));assertFalse(labels.contains("Đổi ngôn ngữ"))
        for(c in "heart")tap(c.toString())
        assertEquals(listOf("FINISH"),emitted)
        tap("❤️");assertEquals("EMOJI:❤️",emitted.last())
        tap("Đóng tìm emoji");layout();assertEquals(dev.luma.keyboard.ui.LayoutMode.EMOJI,view.mode)
        val (_,y)=center(view,"Tìm emoji");assertTrue(y<100)
        tap("ABC");assertEquals(dev.luma.keyboard.ui.LayoutMode.LETTERS,view.mode)
    }
    @Test fun emojiCategoryTabsSwitchContentAndHorizontalDragDoesNotInsertText() {
        val view=create();val out=mutableListOf<String>();view.onKey=out::add
        val entries=listOf(1 to "😀",2 to "👋",4 to "🐵",5 to "🍇",6 to "🌍",7 to "🎃",8 to "👓",9 to "🏧",10 to "🏁")
        view.repository=dev.luma.keyboard.emoji.EmojiRepository(entries.map {dev.luma.keyboard.emoji.EmojiEntry(it.second,it.first,"")})
        fun layout(){view.measure(View.MeasureSpec.makeMeasureSpec(786,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1300,View.MeasureSpec.AT_MOST));view.layout(0,0,view.measuredWidth,view.measuredHeight)}
        fun tap(label: String){val(x,y)=center(view,label);event(view,MotionEvent.ACTION_DOWN,x,y);event(view,MotionEvent.ACTION_UP,x,y)}
        tap("Emoji");layout();assertEquals(listOf("FINISH"),out)
        tap("Động vật và thiên nhiên")
        assertNotNull(center(view,"🐵"))
        val (x,y)=center(view,"Đồ ăn")
        event(view,MotionEvent.ACTION_DOWN,x,y)
        for(delta in 10..280 step 10)event(view,MotionEvent.ACTION_MOVE,x-delta,y)
        event(view,MotionEvent.ACTION_UP,x-280,y)
        assertEquals(listOf("FINISH"),out)
        val provider=view.accessibilityNodeProvider
        for((id,glyph)in entries) {
            val label=view.repository!!.groups[id]
            val index=(0..100).first {provider.createAccessibilityNodeInfo(it)?.text?.toString()==label}
            assertTrue(provider.performAction(index,android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK,null))
            assertTrue(provider.createAccessibilityNodeInfo(index)!!.isSelected)
            assertNotNull(center(view,glyph))
        }
        tap("Gần đây")
        val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(bitmap));bitmap.recycle()
        assertEquals(listOf("FINISH"),out)
        tap("ABC");assertEquals(dev.luma.keyboard.ui.LayoutMode.LETTERS,view.mode)
    }
    @Test fun optionalNumberRowAndDedicatedPunctuationRespectPasswordPolicy() {
        val p=KeyboardPreferences(options=dev.luma.keyboard.settings.TypingOptions(numberRow=true,commaKey=true,periodKey=true,emojiKey=false))
        val normal=dev.luma.keyboard.ui.KeyboardLayout.rows(dev.luma.keyboard.ui.LayoutMode.LETTERS,EditorPolicy(1),p.language,p)
        assertEquals("1234567890",normal[0].joinToString(""){it.value});assertTrue(normal.last().any{it.value==","});assertFalse(normal.last().any{it.value=="EMOJI"})
        val password=dev.luma.keyboard.ui.KeyboardLayout.rows(dev.luma.keyboard.ui.LayoutMode.LETTERS,EditorPolicy(0x81),p.language,p)
        assertEquals("qwertyuiop",password[0].joinToString(""){it.value})
        val enabled=p.copy(options=p.options.copy(passwordNumberRow=true))
        assertEquals("1234567890",dev.luma.keyboard.ui.KeyboardLayout.rows(dev.luma.keyboard.ui.LayoutMode.LETTERS,EditorPolicy(0x81),enabled.language,enabled)[0].joinToString(""){it.value})
    }
    @Test fun flickSymbolCommitsOneSymbolAndDoesNotStartGlide() {
        val view=create();view.updateState(KeyboardPreferences(options=dev.luma.keyboard.settings.TypingOptions(flickSymbols=true)),EditorPolicy(1),false,false)
        val emitted=mutableListOf<String>();view.onKey={emitted.add(it)};var glides=0;view.onGlide={glides++}
        val (x,y)=center(view,"q");event(view,MotionEvent.ACTION_DOWN,x,y)
        for(delta in 2..80 step 2)event(view,MotionEvent.ACTION_MOVE,x,y+delta)
        event(view,MotionEvent.ACTION_UP,x,y+80)
        assertEquals(listOf("LITERAL:1"),emitted);assertEquals(0,glides)
    }
    @Test fun candidatePagerUpdateKeepsHeldLetterHighlightedAndCommitsOriginalKey() {
        val view=create();val events=ArrayList<String>();view.onKey=events::add
        view.updateState(view.preferences.copy(language=dev.luma.keyboard.engine.InputLanguage.CHINESE_PINYIN),EditorPolicy(1),false,false)
        view.setCandidates(listOf("one","two","three"))
        val (x,y)=center(view,"q");event(view,MotionEvent.ACTION_DOWN,x,y)
        view.setCandidates(listOf("a","b","c","d"))
        val bitmap=Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888);view.draw(Canvas(bitmap))
        assertEquals(android.graphics.Color.rgb(184,190,200),bitmap.getPixel((x-10).toInt(),(y+18).toInt()))
        event(view,MotionEvent.ACTION_UP,x,y);assertEquals(listOf("q"),events)
    }

    @Test fun adaptiveTouchIsSeparateFromSuggestionsAndNeverChangesProtectedFieldsOrCenters() {
        val view=create();val out=ArrayList<String>();view.onKey=out::add
        val priors=mapOf('e' to .999,'r' to .001)
        fun atBoundary(policy: EditorPolicy,enabled: Boolean=true): String {
            out.clear();view.resetTouchState()
            view.updateState(KeyboardPreferences(options=dev.luma.keyboard.settings.TypingOptions(smartTouch=enabled,suggestWords=false,suggestionStrip=false)),policy,false,false)
            view.measure(View.MeasureSpec.makeMeasureSpec(786,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1200,View.MeasureSpec.AT_MOST));view.layout(0,0,view.measuredWidth,view.measuredHeight)
            view.setTouchPriors(priors)
            val (ex,ey)=center(view,"e");val (rx,_)=center(view,"r");val x=(ex+rx)/2+(rx-ex)*.035f
            event(view,MotionEvent.ACTION_DOWN,x,ey);event(view,MotionEvent.ACTION_UP,x,ey)
            return out.single()
        }
        assertEquals("e",atBoundary(EditorPolicy(1)))
        assertEquals("r",atBoundary(EditorPolicy(1),false))
        for(policy in listOf(EditorPolicy(0x81),EditorPolicy(0x21),EditorPolicy(0x11),EditorPolicy(1,0x1000000)))assertEquals("r",atBoundary(policy))
        atBoundary(EditorPolicy(1));out.clear();val (x,y)=center(view,"r")
        event(view,MotionEvent.ACTION_DOWN,x,y);event(view,MotionEvent.ACTION_UP,x,y);assertEquals(listOf("r"),out)
    }
    @Test fun downwardSymbolFlickUsesPhysicalKeyEvenWhenTapWouldDecodeNeighbor() {
        val view=create();val out=ArrayList<String>();view.onKey=out::add
        view.updateState(KeyboardPreferences(options=dev.luma.keyboard.settings.TypingOptions(flickSymbols=true,smartTouch=true)),EditorPolicy(1),false,false)
        view.setTouchPriors(mapOf('q' to .001,'w' to .999))
        val (qx,y)=center(view,"q");val (wx,_)=center(view,"w");val x=(qx+wx)/2-(wx-qx)*.035f
        event(view,MotionEvent.ACTION_DOWN,x,y)
        for(d in 2..80 step 2)event(view,MotionEvent.ACTION_MOVE,x,y+d)
        event(view,MotionEvent.ACTION_UP,x,y+80)
        assertEquals(listOf("LITERAL:1"),out)
    }

}
