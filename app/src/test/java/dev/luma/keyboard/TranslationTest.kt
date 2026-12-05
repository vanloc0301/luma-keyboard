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
import org.json.JSONArray
import org.json.JSONObject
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

    @Test fun cloudNeedsOptInAndFallsBackOnNetworkLossOrProviderError() {
        val activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
        val keys=IosKeyboardView(activity)
        val settings=OnlineTranslationSettings(activity)
        val localRequests=mutableListOf<String>()
        val cloudRequests=mutableListOf<String>()
        val inserted=mutableListOf<String>()
        var network=true
        var model=false
        var denied=false
        var validated=true
        val selected=OnlineTranslationProvider.MICROSOFT
        val engine=object: TranslationEngine {
            override suspend fun ready(source: String,target: String)=model
            override suspend fun download(source: String,target: String,wifiOnly: Boolean)=error("Download requires consent")
            override suspend fun translate(source: String,target: String,text: String): String {
                localRequests.add(text)
                return "local $text"
            }
            override fun close(){}
        }
        val online=object: OnlineTranslator {
            override fun available()=network
            override suspend fun translate(credentials: OnlineTranslationCredentials,source: String,target: String,text: String): String {
                assertEquals(selected,credentials.provider)
                cloudRequests.add(text)
                if(denied)throw OnlineTranslationException(403)
                return "cloud $text"
            }
        }
        val controller=KeyboardTranslator(activity,scope,keys,{3L},{emptyList()},{inserted.add(it);true},{},engine,online,settings) {
            if(validated)OnlineTranslationCredentials(selected,"test-placeholder","") else null
        }
        val panel=controller.view
        activity.setContentView(panel)
        fun enter(text: String) {
            panel.editor.setText(text)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        }
        fun hasVisibleView(description: String): Boolean =
            arrayListOf<View>().apply { panel.findViewsWithText(this,description,View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION) }
                .any {it.visibility==View.VISIBLE}

        assertFalse(settings.enabled)
        controller.open(KeyboardPreferences(),3)
        enter("mặc định")
        assertTrue(cloudRequests.isEmpty())
        assertTrue(hasVisibleView("Tải gói dịch"))

        settings.enabled=true
        validated=false
        enter("thiếu key")
        assertTrue(cloudRequests.isEmpty())
        validated=true
        enter("xin chào")
        assertEquals("cloud xin chào",controller.draft.result)
        assertEquals(listOf("xin chào"),cloudRequests)
        assertTrue(localRequests.isEmpty())
        assertFalse(hasVisibleView("Powered by Google Translate"))
        controller.handle("RETURN")
        assertTrue(inserted.isEmpty())
        panel.onInsert()
        assertEquals(listOf("cloud xin chào"),inserted)

        model=true
        controller.close()
        controller.open(KeyboardPreferences(),3)
        network=false
        enter("mất mạng")
        assertEquals("local mất mạng",controller.draft.result)
        assertEquals(listOf("xin chào"),cloudRequests)
        assertTrue(hasVisibleView("Powered by Google Translate"))

        network=true
        denied=true
        enter("lỗi key")
        assertEquals("local lỗi key",controller.draft.result)
        enter("câu tiếp")
        assertEquals("local câu tiếp",controller.draft.result)
        assertEquals(listOf("xin chào","lỗi key"),cloudRequests)
        assertEquals(listOf("cloud xin chào"),inserted)
        controller.close();scope.cancel();activity.finish()
    }

    @Test fun cloudRequestsUseProviderLanguageCodesAndReadTheirResponseFormats() {
        val text="Tiếng Việt: \"xin chào\"\n"
        val google=translationRequest(OnlineTranslationProvider.GOOGLE,"vi","he",text)
        assertEquals("https://translation.googleapis.com/language/translate/v2",google.url)
        assertEquals(text,JSONObject(google.body).getString("q"))
        assertEquals("iw",JSONObject(google.body).getString("target"))
        assertEquals("שלום",translationText(OnlineTranslationProvider.GOOGLE,
            """{"data":{"translations":[{"translatedText":"שלום"}]}}"""))
        val azure=translationRequest(OnlineTranslationProvider.MICROSOFT,"zh","tl",text)
        assertTrue(azure.url.endsWith("from=zh-Hans&to=fil"))
        assertEquals(text,JSONArray(azure.body).getJSONObject(0).getString("Text"))
        assertEquals("Chào bạn",translationText(OnlineTranslationProvider.MICROSOFT,
            """[{"translations":[{"text":"Chào bạn","to":"vi"}]}]"""))
    }
}
