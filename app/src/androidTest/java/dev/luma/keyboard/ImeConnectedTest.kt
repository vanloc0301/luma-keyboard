package dev.luma.keyboard

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.MotionEvent
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.luma.keyboard.debug.EditorFixtureActivity
import dev.luma.keyboard.settings.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Run after manually enabling/selecting Luma. Never changes the user's default IME. */
@RunWith(AndroidJUnit4::class)
class ImeConnectedTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context=instrumentation.targetContext
    private fun find(label: String, action: String?=null): AccessibilityNodeInfo? {
        fun descend(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if(n==null) return null
            if((n.text?.toString()==label || n.contentDescription?.toString()==label) &&
                (action==null || n.actionList.any { it.label?.toString()==action }))return n
            for(i in 0 until n.childCount) { descend(n.getChild(i))?.let { return it } }
            return null
        }
        val automation=instrumentation.uiAutomation
        automation.serviceInfo=automation.serviceInfo.apply { flags=flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        return automation.windows.filter { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            .firstNotNullOfOrNull { descend(it.root) }
    }
    private fun awaitIme(scenario: ActivityScenario<EditorFixtureActivity>) {
        val end=SystemClock.uptimeMillis()+10000
        var tapAt=SystemClock.uptimeMillis()+450
        while(SystemClock.uptimeMillis()<end) {
            var visible=false
            val target=Rect()
            scenario.onActivity { activity ->
                val editor=activity.editor
                visible=ViewCompat.getRootWindowInsets(editor)?.isVisible(WindowInsetsCompat.Type.ime())==true
                if(!visible && editor.hasWindowFocus() && SystemClock.uptimeMillis()>=tapAt) {
                    val location=IntArray(2).also(editor::getLocationOnScreen)
                    target.set(location[0],location[1],location[0]+editor.width,location[1]+editor.height)
                }
            }
            if(visible) {
                // Window insets can become visible at the start of the slide-in animation.
                instrumentation.uiAutomation.waitForIdle(250,4000)
                return
            }
            if(!target.isEmpty) {
                val now=SystemClock.uptimeMillis()
                val x=target.right-target.width()*.15f
                injectTouch(now,MotionEvent.ACTION_DOWN,x,target.exactCenterY())
                injectTouch(now,MotionEvent.ACTION_UP,x,target.exactCenterY())
                tapAt=now+1000
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("Bàn phím chưa hiện trong trình soạn thảo kiểm thử")
    }
    private fun injectTouch(start: Long,action: Int,x: Float,y: Float) {
        val event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,x,y,0)
        event.source=android.view.InputDevice.SOURCE_TOUCHSCREEN
        try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event,true)) } finally { event.recycle() }
    }
    private fun waitForKey(label: String, action: String?=null): AccessibilityNodeInfo {
        val end=SystemClock.uptimeMillis()+10000
        while(SystemClock.uptimeMillis()<end) { find(label,action)?.let { return it };SystemClock.sleep(100) }
        throw AssertionError("Không tìm thấy phím $label ${action.orEmpty()}; cần chọn Luma và tắt trình đọc màn hình khác khi chạy test")
    }
    @Test fun upwardSwipesCommitContextAndReplaceTelexCompositionInNativeEditor() {
        val current=Settings.Secure.getString(context.contentResolver,Settings.Secure.DEFAULT_INPUT_METHOD)
        assertTrue("Chọn Luma trước khi chạy",current?.startsWith("${context.packageName}/")==true)
        val store=SettingsStore(context)
        val before=runBlocking { store.preferences.first() }
        runBlocking { store.save(before.copy(autoCap=false,options=before.options.copy(flickWords=true,suggestWords=true))) }
        try {
            for(completePrefix in listOf(false,true)) {
                val intent=Intent(context,EditorFixtureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra("testLanguage","TELEX").putExtra("initialText","hẹn ")
                ActivityScenario.launch<EditorFixtureActivity>(intent).use { scenario ->
                    awaitIme(scenario)
                    if(completePrefix)assertTrue(waitForKey("g").performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    val key=waitForKey(if(completePrefix)"a" else "g","Nhập gặp")
                    val bounds=Rect().also(key::getBoundsInScreen)
                    val start=SystemClock.uptimeMillis()
                    val x=bounds.exactCenterX()
                    val y=bounds.exactCenterY()
                    val lift=bounds.height()*.72f
                    for(i in 0..6) {
                        val action=when(i) { 0 -> MotionEvent.ACTION_DOWN;6 -> MotionEvent.ACTION_UP;else -> MotionEvent.ACTION_MOVE }
                        injectTouch(start,action,x,y-lift*i/6)
                    }
                    instrumentation.waitForIdleSync()
                    scenario.onActivity { assertEquals("hẹn gặp ",it.editor.text.toString()) }
                }
            }
        } finally {
            runBlocking { store.save(before) }
        }
    }
    @Test fun selectedSystemImeComposesTelexInNativeEditor() {
        val current=Settings.Secure.getString(context.contentResolver,Settings.Secure.DEFAULT_INPUT_METHOD)
        assertTrue("Chọn Luma và Telex trước khi chạy",current?.startsWith("${context.packageName}/")==true)
        val intent=Intent(context,EditorFixtureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<EditorFixtureActivity>(intent).use { scenario ->
            awaitIme(scenario)
            for(char in "tieengs") {
                assertTrue(waitForKey(char.toString()).performAction(AccessibilityNodeInfo.ACTION_CLICK))
                instrumentation.waitForIdleSync()
            }
            waitForKey("Dấu cách. Giữ để di chuyển con trỏ").performAction(AccessibilityNodeInfo.ACTION_CLICK)
            instrumentation.waitForIdleSync()
            scenario.onActivity { assertEquals("tiếng ",it.editor.text.toString().lowercase(java.util.Locale.ROOT)) }
        }
    }
}
