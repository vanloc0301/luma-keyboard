package dev.luma.keyboard

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import dev.luma.keyboard.engine.InputLanguage
import dev.luma.keyboard.settings.KeyboardPreferences
import dev.luma.keyboard.translation.*
import dev.luma.keyboard.ui.IosKeyboardView
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class TranslationTest {
    @Test @Config(qualifiers="w360dp-h800dp-xhdpi") fun compactPanelDoesNotReserveEmptyResultOrSeparateActionRows() {
        val activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        val panel=TranslationPanel(activity);activity.setContentView(panel)
        panel.status(TranslationStatus.READY)
        fun height(): Int {panel.measure(android.view.View.MeasureSpec.makeMeasureSpec(720,android.view.View.MeasureSpec.EXACTLY),android.view.View.MeasureSpec.makeMeasureSpec(800,android.view.View.MeasureSpec.AT_MOST));panel.layout(0,0,720,panel.measuredHeight);return panel.height}
        assertTrue("Empty panel must stay within two compact rows",height()<=180)
        panel.result("Hello");val oneLineHeight=height()
        assertTrue("A short result stays compact",oneLineHeight<=240)
        panel.result("First line\nSecond line")
        val twoLineHeight=height()
        assertTrue("Two lines add one text row: $oneLineHeight -> $twoLineHeight",twoLineHeight in oneLineHeight+1..oneLineHeight+42)
        panel.result("First line\nSecond line\nThird line")
        assertEquals(twoLineHeight,height())
        panel.result("");assertTrue(height()<=180)
        activity.finish()
    }
    @Test fun draftRejectsOldTextLanguageAndFieldResultsAndWipesOnClose() {
        val draft=TranslationDraft();draft.open(7,"vi","en");draft.edit("xin chào");val old=draft.version
        draft.edit("chào bạn");assertFalse(draft.accept(old,7,"old"))
        val current=draft.version;assertFalse(draft.accept(current,8,"wrong editor"))
        assertTrue(draft.accept(current,7,"hello"));draft.languages("en","vi");assertEquals("",draft.result)
        assertFalse(draft.accept(current,7,"old pair"));draft.close();assertEquals("",draft.text);assertEquals("",draft.result)
    }
    @Test fun supportedCatalogAndSpaceLabelsAreConsistentAcrossLayouts() {
        assertTrue(TranslationLanguages.all.size>=50)
        assertEquals(TranslationLanguages.all.size,TranslationLanguages.all.map {it.code}.distinct().size)
        assertEquals("dấu cách",InputLanguage.TELEX.spaceLabel);assertEquals("空格",InputLanguage.CHINESE_PINYIN.spaceLabel)
        InputLanguage.entries.forEach {assertTrue(it.spaceLabel.isNotBlank())}
    }
    @Test fun sourceEditorUsesVietnameseWithoutLeakingBeforeExplicitInsert() {
        val activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
        val keys=IosKeyboardView(activity);val inserted=mutableListOf<String>();var field=3L
        val engine=object: TranslationEngine {
            override suspend fun ready(source: String,target: String)=true
            override suspend fun download(source: String,target: String,wifiOnly: Boolean){}
            override suspend fun translate(source: String,target: String,text: String)="result:$text"
            override fun close(){}
        }
        val controller=KeyboardTranslator(activity,scope,keys,{field},{emptyList()},{inserted.add(it);true},{},engine)
        activity.setContentView(LinearLayout(activity).apply {orientation=LinearLayout.VERTICAL;addView(controller.view);addView(keys)})
        controller.open(KeyboardPreferences(autoCap=false),field)
        "tieengs".forEach {controller.handle(it.toString())}
        assertEquals("tiếng",controller.view.editor.text.toString());assertTrue(inserted.isEmpty())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals("result:tiếng",controller.draft.result)
        controller.view.onInsert();assertEquals(listOf("result:tiếng"),inserted)
        assertEquals("",controller.view.editor.text.toString());controller.view.onInsert();assertEquals(1,inserted.size)
        "hello".forEach {controller.handle(it.toString())};shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));field++
        controller.view.onInsert();assertEquals(1,inserted.size)
        controller.close();scope.cancel();activity.finish()
    }

    @Test fun modelCheckKeepsCurrentDraftAndSwapRetranslatesWithoutCommittingToHost() {
        val activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
        val keys=IosKeyboardView(activity)
        val ready=CompletableDeferred<Boolean>()
        val requests=mutableListOf<Triple<String,String,String>>()
        val attempts=mutableListOf<String>()
        var canInsert=false
        val engine=object: TranslationEngine {
            override suspend fun ready(source: String,target: String)=ready.await()
            override suspend fun download(source: String,target: String,wifiOnly: Boolean)=error("Unexpected download")
            override suspend fun translate(source: String,target: String,text: String): String {
                requests.add(Triple(source,target,text))
                return if(source=="vi")"Hello" else "Xin chào"
            }
            override fun close(){}
        }
        val controller=KeyboardTranslator(activity,scope,keys,{3L},{emptyList()}, {attempts.add(it);canInsert},{},engine)
        val panel=controller.view
        activity.setContentView(LinearLayout(activity).apply {orientation=LinearLayout.VERTICAL;addView(panel);addView(keys)})
        fun findAction(view: View,label: String): View? {
            if(view.contentDescription==label)return view
            if(view !is ViewGroup)return null
            return (0 until view.childCount).firstNotNullOfOrNull {findAction(view.getChildAt(it),label)}
        }
        fun advance(){shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))}
        controller.open(KeyboardPreferences(autoCap=false),3)
        panel.editor.setText("xin")
        panel.editor.setText("xin chào")
        assertFalse(findAction(panel,"Chèn bản dịch")!!.isEnabled)
        advance();assertTrue(requests.isEmpty())
        ready.complete(true);advance()
        assertEquals(listOf(Triple("vi","en","xin chào")),requests)
        assertTrue(findAction(panel,"Chèn bản dịch")!!.isEnabled)
        panel.onSwap()
        assertEquals("Hello",panel.editor.text.toString())
        assertEquals(InputLanguage.ENGLISH,keys.preferences.language)
        assertFalse(findAction(panel,"Chèn bản dịch")!!.isEnabled)
        assertTrue(attempts.isEmpty())
        advance();assertEquals(Triple("en","vi","Hello"),requests.last())
        panel.onInsert();assertEquals("Hello",panel.editor.text.toString())
        assertEquals("Xin chào",controller.draft.result)
        canInsert=true;panel.onInsert();assertEquals("",panel.editor.text.toString())
        assertEquals(listOf("Xin chào","Xin chào"),attempts)
        controller.close();scope.cancel();activity.finish()
    }
    @Test fun sentenceSplitterRoundTripsAndKeepsSpacingAndLines() {
        val text="Xin chào. Bạn khỏe không?  Tôi ổn!\nDòng hai…  cuối。次"
        val parts=SentenceSplitter.split(text);assertEquals(text,parts.joinToString(""));assertTrue(parts.size>=5)
        val out=runBlocking {SentenceSplitter.translate(" a. b\n\nc ") {"[$it]"}}
        assertEquals(" [a.] [b]\n\n[c] ",out)
    }
}
