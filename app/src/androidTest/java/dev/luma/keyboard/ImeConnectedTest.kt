package dev.luma.keyboard

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Rect
import android.os.Build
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
import dev.luma.keyboard.settings.LearningStore
import dev.luma.keyboard.settings.SettingsStore
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run after manually enabling/selecting Luma. Never changes the user's default IME. */
@RunWith(AndroidJUnit4::class)
class ImeConnectedTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context=instrumentation.targetContext
    private fun find(label: String, action: String?=null,enabled: Boolean?=null): AccessibilityNodeInfo? {
        fun descend(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if(n==null) return null
            if((n.text?.toString()==label || n.contentDescription?.toString()==label) &&
                (action==null || n.actionList.any { it.label?.toString()==action }) &&
                (enabled==null || n.isEnabled==enabled))return n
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
        var relaunched=false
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
            if(!relaunched && SystemClock.uptimeMillis()>end-7500) {
                // Android can leave the first test activity without IME insets control after instrumentation starts.
                scenario.recreate()
                relaunched=true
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
    private fun waitForKey(label: String, action: String?=null,enabled: Boolean?=null): AccessibilityNodeInfo {
        val end=SystemClock.uptimeMillis()+10000
        while(SystemClock.uptimeMillis()<end) { find(label,action,enabled)?.let { return it };SystemClock.sleep(100) }
        throw AssertionError("Không tìm thấy phím $label ${action.orEmpty()}; cần chọn Luma và tắt trình đọc màn hình khác khi chạy test")
    }
    private fun assertEditorText(scenario: ActivityScenario<EditorFixtureActivity>,expected: String) {
        val deadline=SystemClock.uptimeMillis()+3000
        var actual=""
        while(SystemClock.uptimeMillis()<deadline) {
            scenario.onActivity { actual=it.editor.text.toString() }
            if(expected==actual)return
            SystemClock.sleep(50)
        }
        assertEquals(expected,actual)
    }
    private fun swipeUpFrom(key: AccessibilityNodeInfo) {
        val bounds=Rect().also(key::getBoundsInScreen)
        val start=SystemClock.uptimeMillis()
        for(i in 0..6) {
            val action=when(i) {0->MotionEvent.ACTION_DOWN;6->MotionEvent.ACTION_UP;else->MotionEvent.ACTION_MOVE}
            injectTouch(start,action,bounds.exactCenterX(),bounds.exactCenterY()-bounds.height()*.72f*i/6)
        }
    }

    @Test fun downwardSwipeFromToolbarHidesImeAndDoesNotActivateTheButton() {
        val store=SettingsStore(context)
        val before=runBlocking { store.preferences.first() }
        runBlocking { store.save(before.copy(options=before.options.copy(topToolbar=true,swipeToDismiss=true))) }
        try {
            val intent=Intent(context,EditorFixtureActivity::class.java).putExtra("initialText","hẹn ")
            ActivityScenario.launch<EditorFixtureActivity>(intent).use { scenario ->
                awaitIme(scenario)
                val key=waitForKey("Hoàn tác")
                val bounds=Rect().also(key::getBoundsInScreen)
                val start=SystemClock.uptimeMillis()
                for(i in 0..6) {
                    val action=when(i) {0->MotionEvent.ACTION_DOWN;6->MotionEvent.ACTION_UP;else->MotionEvent.ACTION_MOVE}
                    injectTouch(start,action,bounds.exactCenterX(),bounds.exactCenterY()+bounds.height()*1.4f*i/6)
                }
                val deadline=SystemClock.uptimeMillis()+4000
                var visible=true
                while(visible && SystemClock.uptimeMillis()<deadline) {
                    scenario.onActivity {
                        visible=ViewCompat.getRootWindowInsets(it.editor)?.isVisible(WindowInsetsCompat.Type.ime())==true
                    }
                    if(visible)SystemClock.sleep(50)
                }
                assertFalse(visible)
                assertEditorText(scenario,"hẹn ")
            }
        } finally {
            runBlocking { store.save(before) }
        }
    }

    @Test fun vietnameseAutoCorrectionUsesLearnedContextAtSpace() {
        assumeTrue("Uses only the emulator's temporary learning store",Build.HARDWARE.contains("ranchu"))
        val store=SettingsStore(context)
        val learning=LearningStore(context)
        val before=runBlocking { store.preferences.first() }
        val original=runBlocking { learning.state.first() }
        assumeTrue("Requires an empty learning store",original.memory.words.isEmpty() && original.memory.pairs.isEmpty())
        runBlocking {
            learning.setEnabled(true)
            val epoch=learning.state.first().epoch
            repeat(3) { learning.record("vi","minok","hẹn",epoch) }
            store.save(before.copy(autoCap=false,options=before.options.copy(autoCorrection=true,flickWords=false)))
        }
        try {
            val intent=Intent(context,EditorFixtureActivity::class.java)
                .putExtra("testLanguage","TELEX").putExtra("initialText","hẹn ")
            ActivityScenario.launch<EditorFixtureActivity>(intent).use { scenario ->
                awaitIme(scenario)
                for(char in "minko")assertTrue(waitForKey(char.toString()).performAction(AccessibilityNodeInfo.ACTION_CLICK))
                assertTrue(waitForKey("Dấu cách. Giữ để di chuyển con trỏ").performAction(AccessibilityNodeInfo.ACTION_CLICK))
                assertEditorText(scenario,"hẹn minok ")
                assertTrue(waitForKey("Xóa").performAction(AccessibilityNodeInfo.ACTION_CLICK))
                assertEditorText(scenario,"hẹn minko")
            }
        } finally {
            runBlocking {
                learning.clear()
                if(!original.enabled)learning.setEnabled(false)
                store.save(before)
            }
        }
    }

    @Test fun bilingualPhraseFlickReplacesThePartialWordAndKeepsTheSentencePrefix() {
        val store=SettingsStore(context)
        val before=runBlocking { store.preferences.first() }
        runBlocking { store.save(before.copy(autoCap=false,
            options=before.options.copy(flickWords=true,topToolbar=true,suggestWords=false,clipboardEnabled=false))) }
        try {
            val fixtures=listOf(
                Triple("TELEX","Mình đang trên ","đường về nhà"),
                Triple("ENGLISH","I will be ","back in a minute")
            )
            for((language,prefix,phrase) in fixtures) {
                val intent=Intent(context,EditorFixtureActivity::class.java)
                    .putExtra("testLanguage",language).putExtra("initialText",prefix)
                ActivityScenario.launch<EditorFixtureActivity>(intent).use { scenario ->
                    awaitIme(scenario)
                    assertNull(find("Đổi ngôn ngữ"))
                    val (partial,target)=if(language=="TELEX")"d" to "u" else "b" to "a"
                    assertTrue(waitForKey(partial).performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    swipeUpFrom(waitForKey(target,"Nhập $phrase"))
                    assertEditorText(scenario,prefix+phrase+" ")
                }
            }
        } finally {
            runBlocking { store.save(before) }
        }
    }

    @Test fun toolbarCopiesSelectionPastesAndDelegatesUndoRedoToTheEditor() {
        assumeTrue("Uses only an emulator clipboard",Build.HARDWARE.contains("ranchu"))
        if(Build.VERSION.SDK_INT<28)return
        val store=SettingsStore(context)
        val before=runBlocking { store.preferences.first() }
        runBlocking { store.save(before.copy(options=before.options.copy(topToolbar=true,clipboardEnabled=false))) }
        val clipboard=context.getSystemService(ClipboardManager::class.java)
        clipboard.clearPrimaryClip()
        try {
            val intent=Intent(context,EditorFixtureActivity::class.java).putExtra("initialText","abc")
            ActivityScenario.launch<EditorFixtureActivity>(intent).use { scenario ->
                awaitIme(scenario)
                waitForKey("Sao chép",enabled=false)
                waitForKey("Dán",enabled=false)
                scenario.onActivity { it.editor.setSelection(0,3) }
                assertTrue(waitForKey("Sao chép",enabled=true).performAction(AccessibilityNodeInfo.ACTION_CLICK))
                waitForKey("Dán",enabled=true)
                scenario.onActivity { it.editor.setSelection(3) }
                waitForKey("Sao chép",enabled=false)
                assertTrue(waitForKey("Dán",enabled=true).performAction(AccessibilityNodeInfo.ACTION_CLICK))
                assertEditorText(scenario,"abcabc")
                assertTrue(waitForKey("Hoàn tác").performAction(AccessibilityNodeInfo.ACTION_CLICK))
                assertEditorText(scenario,"abc")
                assertTrue(waitForKey("Làm lại").performAction(AccessibilityNodeInfo.ACTION_CLICK))
                assertEditorText(scenario,"abcabc")
            }
        } finally {
            clipboard.clearPrimaryClip()
            runBlocking { store.save(before) }
        }
    }

    @Test fun optedInLearningConfirmsRepeatedFlickChoicesAsWordPairs() {
        assumeTrue("Uses only the emulator's temporary learning store",Build.HARDWARE.contains("ranchu"))
        val store=SettingsStore(context)
        val learning=LearningStore(context)
        val before=runBlocking { store.preferences.first() }
        val original=runBlocking { learning.state.first() }
        assumeTrue("Requires an empty learning store",original.memory.words.isEmpty() && original.memory.pairs.isEmpty())
        runBlocking {
            learning.setEnabled(true)
            store.save(before.copy(autoCap=false,options=before.options.copy(flickWords=true,suggestWords=true,clipboardEnabled=false)))
        }
        try {
            repeat(2) {
                val intent=Intent(context,EditorFixtureActivity::class.java).putExtra("testLanguage","TELEX")
                ActivityScenario.launch<EditorFixtureActivity>(intent).use { scenario ->
                    awaitIme(scenario)
                    for(char in "henj")assertTrue(waitForKey(char.toString()).performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    assertTrue(waitForKey("Dấu cách. Giữ để di chuyển con trỏ").performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    for((letter,label) in listOf("g" to "Nhập gặp","l" to "Nhập lại")) {
                        val key=waitForKey(letter,label)
                        val action=key.actionList.single { it.label==label }
                        assertTrue(key.performAction(action.id))
                    }
                    assertEditorText(scenario,"hẹn gặp lại ")
                }
            }
            val learned=runBlocking { withTimeout(5000) {
                learning.state.first { state -> state.memory.pairs.any { it.previous=="hẹn" && it.word=="gặp" && it.count==2 } }
            } }
            assertTrue(learned.memory.words.any { it.word=="gặp" && it.count==2 })
        } finally {
            runBlocking {
                learning.clear()
                if(!original.enabled)learning.setEnabled(false)
                store.save(before)
            }
        }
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
                    swipeUpFrom(key)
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
