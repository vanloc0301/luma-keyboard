package dev.luma.keyboard.ui

import android.animation.ValueAnimator
import dev.luma.keyboard.engine.TrackpadMotion
import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.LinearInterpolator
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import dev.luma.keyboard.ibbkey.IBBKeyFeatures
import dev.luma.keyboard.ibbkey.EmailCompletions
import androidx.core.graphics.ColorUtils
import dev.luma.keyboard.emoji.EmojiRepository
import dev.luma.keyboard.R
import dev.luma.keyboard.diagnostics.ImePerformance
import dev.luma.keyboard.engine.EditorPolicy
import dev.luma.keyboard.engine.FlickWord
import dev.luma.keyboard.engine.StrokePoint
import dev.luma.keyboard.engine.TouchDecoder
import dev.luma.keyboard.engine.TouchParams
import dev.luma.keyboard.engine.TouchKey
import dev.luma.keyboard.settings.*
import kotlin.math.*
import java.text.Normalizer
import java.util.Locale

/** Canvas renderer with explicit per-pointer state. No disk, network or dictionary work in touch/draw. */
class IosKeyboardView(context: Context) : View(context) {
    var onKey: (String) -> Unit = {}
    var onFeedback: () -> Unit = {}
    var onGlide: (List<StrokePoint>)->Unit = {}
    var onFlickWord: (FlickWord) -> Boolean = { false }
    var onDismissRequested: () -> Unit = {}
    var preferences = KeyboardPreferences(); private set
    var policy = EditorPolicy(1); private set
    var shifted = false; private set
    var capsLock = false; private set
    private var symbolShift=false
    var mode = LayoutMode.LETTERS; private set
    var repository: EmojiRepository? = null
        set(value) { field = value; updateEmoji(); rebuild(); invalidate() }
    private var group = 1
    private val availableGroups=intArrayOf(0,1,2,4,5,6,7,8,9,10)
    private var categoryOffset=0f
    private val categoryGlyphs=mapOf(0 to "◷",1 to "🙂",2 to "👋",4 to "🐾",5 to "🍎",6 to "🌍",7 to "⚽",8 to "💡",9 to "♥",10 to "🏁")
    private val categoryHeight get()=44f*dp
    private val categoryCell get()=max(44f*dp,boardWidth/availableGroups.size)
    private var page = 0
    private var searching = false
    private var query = ""
    private var emojiResults = emptyList<String>()
    private var candidates=emptyList<String>()
    private var candidateIds=emptyList<String>()
    private var preedit=""
    private var touchPriors=emptyMap<Char,Double>()
    private var touchDecoder=TouchDecoder(emptyList())
    fun setTouchPriors(values: Map<Char,Double>){touchPriors=values}
    private var touchPriorSource: (()->Map<Char,Double>)?=null
    /** Synchronous next-key weights read at tap time, so fast typing never decodes with stale or cleared priors. */
    fun setTouchPriorSource(source: (()->Map<Char,Double>)?){touchPriorSource=source}
    private var candidatePage=0
    private var candidateKeyCount=0
    private var renderConfiguration=resources.configuration.hashCode()
    private val glideStroke=ArrayList<StrokePoint>()
    private var flickWords=emptyList<FlickWord>()
    private var flickPrefix=""
    private data class FlickLabel(val suggestion: FlickWord,val bounds: RectF,val text: String,
        val x: Float,val y: Float,val width: Float,val size: Float,val baseline: Float,val prefixEdge: Float?)
    private var flickLabels=emptyList<FlickLabel>()
    private data class FlyingWord(val label: FlickLabel,val x: Float,val y: Float,val scale: Float)
    private var flyingWord: FlyingWord?=null
    private var flight: ValueAnimator?=null
    private val flickAccessibilityAction=generateViewId()
    private val keys = ArrayList<DrawKey>(64)
    private data class DrawKey(val value: String, val label: String, val bounds: RectF, val special: Boolean = false,
        val symbols: List<String> = emptyList()) {
        val upperLabel=label.uppercase(Locale.ROOT)
    }
    private data class Press(var index: Int, val startX: Float, val startY: Float,
        var x: Float, var y: Float, var cursor: Boolean = false, var handled: Boolean = false,
        var alternatives: List<String> = emptyList(), var alternativeIndex: Int = 0, var job: Runnable? = null,
        val origin: String="",var gliding: Boolean=false,var selectedValue: String=origin,var flicked: Boolean=false,var categoryDrag: Boolean=false,
        val prediction: FlickLabel?=null,var predictionLift: Float=0f,var predictionArmed: Boolean=false,val symbol: String?=null,
        var languageSwipe: Boolean=false,var predictionVelocity: Float=0f,var motionTime: Long=0,
        var motion: TrackpadMotion?=null,var lastX: Float=startX,var lastTime: Long=0L)
    private val presses = LinkedHashMap<Int, Press>()
    private data class HeaderDrag(val x: Float,val y: Float,var moved: Boolean=false)
    private var headerDrag: HeaderDrag?=null
    private val handler = Handler(Looper.getMainLooper())
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelTypeface=resources.getFont(R.font.inter_keyboard)
    private val graphiteKeyTypeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    private val flickPaint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textAlign=Paint.Align.CENTER
        strokeJoin=Paint.Join.ROUND
    }
    private val iconPath = Path()
    private val graphiteRail=LinearGradient(0f,0f,0f,1f,
        intArrayOf(0xffd8dde2.toInt(),0xffa9b0b7.toInt(),0xff707780.toInt(),0xff434a54.toInt()),
        floatArrayOf(0f,.24f,.7f,1f),Shader.TileMode.CLAMP)
    private val railMatrix=Matrix()
    private val graphiteFace=LinearGradient(0f,0f,0f,1f,
        intArrayOf(0xff28282b.toInt(),0xff1c1c1f.toInt(),0xff141416.toInt(),0xff101012.toInt()),
        floatArrayOf(0f,.14f,.65f,1f),Shader.TileMode.CLAMP)
    private val faceMatrix=Matrix()
    private val rect = RectF()
    private var pressedKeys=BooleanArray(64)
    private var bodyCache: HardwareKeyCache?=null
    private var frameUnit=1f
    private var frameFontScale=1f
    private var lastTextSize=Float.NaN
    private var lastTextOffset=0f
    private var drawnTypeface: Typeface?=null
    private var boardLeft = 0f
    private var boardWidth = 0f
    private var referenceWidth=0
    private var hovered = -1
    private var editingEnabled=false
    private var copyEnabled=false
    private var pasteEnabled=false
    var translationMode=false
        set(value){if(field!=value){field=value;rebuild();requestLayout();invalidate()}}
    private val iconKeys=setOf("SHIFT","DELETE","RETURN","EMOJI","LANG","SETTINGS","CATEGORY_PREV","CATEGORY_NEXT","PAGE_PREV","PAGE_NEXT","CLOSE_SEARCH","HANDWRITING","CLIPBOARD","VOICE","TRANSLATE")
    private val editTools=listOf("EDIT_UNDO" to "Hoàn tác","EDIT_REDO" to "Làm lại","EDIT_COPY" to "Sao chép","EDIT_PASTE" to "Dán")
    private val dp = resources.displayMetrics.density
    private val referenceScale get() = if(resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE || referenceWidth==0) 1f else (min(referenceWidth.toFloat(),450*dp)/(375*dp)).coerceIn(.9f,1.2f)
    private val unit get() = dp*referenceScale
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val flickThreshold get()=max(touchSlop+2*dp,min(24*dp,rowHeight*.52f))
    private val showFlickWords get()=preferences.options.flickWords &&
        (preferences.language.supportsFlickWords && IBBKeyFeatures.allowsFlick(policy) ||
            EmailCompletions.allowed(policy) && flickWords.any {it.email!=null}) &&
        mode==LayoutMode.LETTERS && !searching && !translationMode
    private val dark get() = preferences.theme.isDark(resources.configuration.uiMode)
    private val graphite get() = preferences.theme==KeyboardTheme.GRAPHITE
    private val backgroundColor get() = if(graphite) 0xff070709.toInt() else if(ios26) (if(dark)Color.rgb(36,36,38) else Color.rgb(222,224,230)) else if(dark) Color.rgb(51,51,51) else Color.rgb(213,215,223)
    private val foregroundColor get() = if(graphite) 0xffe4e4e6.toInt() else if(dark) Color.WHITE else Color.rgb(18,18,20)
    private val specialColor get() = if(graphite) 0xff222225.toInt() else if(ios26) keyColor else if(dark) Color.rgb(79,79,79) else Color.rgb(232,234,240)
    private val keyColor get() = if(graphite) 0xff171719.toInt() else if(ios26) (if(dark)Color.rgb(78,78,82) else Color.WHITE) else if(dark) Color.rgb(115,115,115) else Color.rgb(250,250,252)
    private val ios26 get() = preferences.options.ios26Style && !graphite
    var glass=false
        set(value) { if(field!=value) { field=value;bodyCache?.invalidate();invalidate() } }
    val surfaceColor get() = if(glass) Color.argb(if(dark)175 else 190,Color.red(backgroundColor),Color.green(backgroundColor),Color.blue(backgroundColor)) else backgroundColor
    private val conversionStrip get() = mode==LayoutMode.LETTERS && !searching && policy.compose &&
        (preferences.language.kana || preferences.language==dev.luma.keyboard.engine.InputLanguage.CHINESE_PINYIN)
    private val landscape get() = resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE
    private val showToolbar get()=preferences.options.topToolbar && IBBKeyFeatures.allowsEditingTools(policy) &&
        !searching && !translationMode && mode!=LayoutMode.EMOJI && mode!=LayoutMode.NUMBER_PAD
    private val toolbarHeight get()=if(showToolbar)(if(landscape)32f else 42f)*unit*(if(graphite).86f else 1f) else 0f
    private val dismissGripHeight get()=if(preferences.options.swipeToDismiss && !showToolbar && !conversionStrip && !translationMode &&
        mode!=LayoutMode.EMOJI && !searching)14f*unit else 0f
    private val topHeight get() = if(mode==LayoutMode.EMOJI)(48f*dp+categoryHeight)else if(searching)48f*dp
        else toolbarHeight+dismissGripHeight+(if(conversionStrip) if(landscape)32f else 42f else 0f)*unit
    private val rowHeight get() = effectiveRowHeight * unit
    private var measuredRowLimit=Float.MAX_VALUE
    private val compactGraphite get() = graphite && !searching && !translationMode &&
        (mode==LayoutMode.LETTERS || mode==LayoutMode.NUMBERS || mode==LayoutMode.SYMBOLS)
    private val lastRowScale get() = if(compactGraphite)1.025f else 1f
    private val effectiveRowHeight get(): Float {
        val preferred=if(landscape)preferences.landscapeRowHeight.coerceIn(28,48) else preferences.rowHeight.coerceIn(42,76)
        return min(preferred*(if(compactGraphite).91f else 1f),measuredRowLimit)
    }
    private val hasHandwriting get()=policy.compose && preferences.language==dev.luma.keyboard.engine.InputLanguage.CHINESE_PINYIN
    private val footerHeight get() = when {
        sideTools || showToolbar && !hasHandwriting -> 0f
        landscape -> 30f * unit
        translationMode -> 42f * unit
        policy.url -> if(preferences.options.languageKey)40f*unit else 0f
        else -> 66f * unit
    }
    /** Phone landscape (iPhone style): tool icons live in narrow side columns, so no footer row steals height. */
    private val sideTools get() = ios26 && landscape && resources.configuration.smallestScreenWidthDp<600 && mode!=LayoutMode.EMOJI && !searching
    private var sideWidth=0f
    private val toolValues=setOf("LANG","TRANSLATE","CLIPBOARD","HANDWRITING","VOICE","CLOSE_TRANSLATION")
    private fun sideTool(key: DrawKey)=sideWidth>0 && key.value in toolValues && (key.bounds.right<=boardLeft+1 || key.bounds.left>=boardLeft+boardWidth-1)
    private val emojiColumns get() = (8f*100/preferences.options.emojiSize).roundToInt().coerceIn(5,10)
    private val emojiCapacity get() = emojiColumns*4
    private val alphabetOffset get() = if(mode==LayoutMode.LETTERS && KeyboardLayout.numberRow(policy,preferences))rowHeight else 0f
    init {
        if(android.os.Build.VERSION.SDK_INT>=29) isForceDarkAllowed=false
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = "Bàn phím Luma"
    }

    fun updateState(prefs: KeyboardPreferences, editor: EditorPolicy, shift: Boolean, locked: Boolean, secondarySymbols: Boolean=shift) {
        ImePerformance.event(2)
        val configuration=resources.configuration.hashCode()
        val configChanged=renderConfiguration!=configuration
        if(!configChanged && prefs==preferences && editor==policy && shift==shifted && locked==capsLock && symbolShift==secondarySymbols)return
        renderConfiguration=configuration
        if(configChanged || prefs!=preferences || editor!=policy || symbolShift!=secondarySymbols)bodyCache?.invalidate()
        val resize = prefs.rowHeight != preferences.rowHeight || prefs.landscapeRowHeight!=preferences.landscapeRowHeight || prefs.verticalGap!=preferences.verticalGap || prefs.keyScale!=preferences.keyScale || prefs.oneHand != preferences.oneHand || prefs.options!=preferences.options ||
            (prefs.theme==KeyboardTheme.GRAPHITE)!=graphite
        val policyChanged = policy != editor
        val languageChanged = prefs.language != preferences.language
        val glideChanged = prefs.glide != preferences.glide
        val recentsChanged = prefs.recentEmoji != preferences.recentEmoji
        preferences = prefs; policy = editor; shifted = shift; capsLock = locked; symbolShift=secondarySymbols
        if(policyChanged) {
            cancelTouches(); searching = false; query = ""
            mode = if(policy.numeric) LayoutMode.NUMBER_PAD else LayoutMode.LETTERS
        }
        if(policy.password) { searching = false; if(mode == LayoutMode.EMOJI) mode = LayoutMode.LETTERS }
        if(resize || policyChanged || languageChanged || glideChanged || configChanged) requestLayout()
        if(recentsChanged && mode==LayoutMode.EMOJI) updateEmoji()
        if(resize || policyChanged || languageChanged || glideChanged || configChanged || (recentsChanged && mode==LayoutMode.EMOJI)) rebuild()
        else refreshFlickLabels()
        invalidate()
    }
    fun setCandidates(words: List<String>,raw: String="",ids: List<String> = words) {
        if(words==candidates && raw==preedit && ids==candidateIds)return
        val hadStrip=conversionStrip
        candidates=words;candidateIds=ids;preedit=raw;candidatePage=0
        if(hadStrip!=conversionStrip){rebuild();requestLayout();invalidate();return}
        if(conversionStrip) {
            // Candidate changes leave letter geometry intact, including pointers already held down.
            val held=presses.values.map {it to keys.getOrNull(it.index)?.value}
            repeat(candidateKeyCount){keys.removeAt(0)}
            val header=candidateKeys();candidateKeyCount=header.size;keys.addAll(0,header)
            ensurePressCapacity()
            for((press,value)in held)press.index=keys.indexOfFirst {it.value==value}
            invalidate()
        }
    }
    fun setFlickWords(words: List<FlickWord>, typed: String="") {
        val prefix=if(words.isEmpty())"" else Normalizer.normalize(typed,Normalizer.Form.NFC)
        if(words==flickWords && prefix==flickPrefix)return
        flickWords=words
        flickPrefix=prefix
        refreshFlickLabels()
        invalidate()
        sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
    }
    private var undoEnabled=false
    private var redoEnabled=false
    fun setEditingState(enabled: Boolean,canCopy: Boolean,canPaste: Boolean,canUndo: Boolean=false,canRedo: Boolean=false) {
        if(editingEnabled==enabled && copyEnabled==canCopy && pasteEnabled==canPaste &&
            undoEnabled==canUndo && redoEnabled==canRedo)return
        editingEnabled=enabled;copyEnabled=canCopy;pasteEnabled=canPaste
        undoEnabled=canUndo;redoEnabled=canRedo
        if(showToolbar) {
            invalidate()
            sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        }
    }

    private fun isKeyEnabled(value: String)=when(value) {
        "EDIT_COPY" -> editingEnabled && copyEnabled
        "EDIT_PASTE" -> editingEnabled && pasteEnabled
        "EDIT_UNDO" -> editingEnabled && undoEnabled
        "EDIT_REDO" -> editingEnabled && redoEnabled
        "CLIPBOARD" -> preferences.options.clipboardEnabled
        else -> true
    }

    private fun refreshFlickLabels() {
        if(!showFlickWords || boardWidth<=18*unit || flickWords.isEmpty()) {
            flickLabels=emptyList()
            return
        }
        flickPaint.typeface=if(graphite && preferences.options.font=="Inter")Typeface.DEFAULT else keyboardTypeface()
        val margin=5*unit
        val left=boardLeft+margin
        val right=boardLeft+boardWidth-margin
        flickLabels=buildList {
            for(suggestion in flickWords) {
                val key=keys.firstOrNull { it.value.singleOrNull()==suggestion.key } ?: continue
                val b=key.bounds
                val text=Normalizer.normalize(flickText(suggestion),Normalizer.Form.NFC)
                val size=min((if(graphite)12f else 13f)*unit*keyboardFontScale(),b.height()*.34f)
                flickPaint.textSize=size
                flickPaint.isFakeBoldText=suggestion.emphasized
                val textWidth=flickPaint.measureText(text)
                val maxTextWidth=right-left-4*unit
                flickPaint.textSize=size*min(1f,maxTextWidth/max(1f,textWidth))
                val measuredWidth=flickPaint.measureText(text)
                val width=ceil(measuredWidth)+4*unit
                val minCenter=left+width/2
                val x=b.centerX().coerceIn(minCenter,max(minCenter,right-width/2))
                if(none { it.bounds.top==b.top && abs(it.x-x)<(it.width+width)/2+margin }) {
                    val y=max(size*.65f+unit,b.top+(if(graphite)1f else 3f)*unit)
                    val baseline=-(flickPaint.ascent()+flickPaint.descent())/2
                    val matched=text.commonPrefixWith(flickPrefix,ignoreCase=true).length
                    val prefixEdge=if(matched==0)null else
                        flickPaint.getRunAdvance(text,0,text.length,0,text.length,false,matched)-measuredWidth/2
                    add(FlickLabel(suggestion,b,text,x,y,width,flickPaint.textSize,baseline,prefixEdge))
                }
            }
        }
    }
    private fun candidateKeys(): List<DrawKey> {
        if(!conversionStrip || width==0)return emptyList()
        val extra=if(candidates.size>3)36*unit else 0f
        val header=ArrayList<DrawKey>(4)
        candidates.drop(candidatePage*3).take(3).forEachIndexed {i,word ->
            val index=candidatePage*3+i;val left=boardLeft+i*(boardWidth-extra)/3
            header.add(DrawKey("CANDIDATE:$index:${candidateIds.getOrNull(index) ?: word}",word,RectF(left,toolbarHeight,left+(boardWidth-extra)/3,topHeight)))
        }
        if(extra>0)header.add(DrawKey("NEXT_CANDIDATES","›",RectF(boardLeft+boardWidth-extra,toolbarHeight,boardLeft+boardWidth,topHeight),true))
        return header
    }

    fun resetTouchState() { cancelTouches(); searching = false; query = "";mode=if(policy.numeric)LayoutMode.NUMBER_PAD else LayoutMode.LETTERS;updateEmoji(); rebuild(); requestLayout(); invalidate() }
    fun closePanel(): Boolean {
        if(mode == LayoutMode.EMOJI || searching) { mode = LayoutMode.LETTERS; searching = false; query = ""; rebuild(); requestLayout(); invalidate(); return true }
        return false
    }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        referenceWidth=MeasureSpec.getSize(widthMeasureSpec)
        val rows = if(mode==LayoutMode.EMOJI)4 else KeyboardLayout.rows(mode,policy,preferences.language,preferences,showToolbar).size
        val rowUnits=rows-1+lastRowScale+if(searching)1f else 0f
        val screenLimit=resources.configuration.screenHeightDp*dp*(if(landscape).72f else .62f)
        val parentLimit=if(MeasureSpec.getMode(heightMeasureSpec)==MeasureSpec.UNSPECIFIED)screenLimit else min(MeasureSpec.getSize(heightMeasureSpec).toFloat(),screenLimit)
        val previous=rowHeight
        measuredRowLimit=((parentLimit-topHeight-footerHeight)/rowUnits/unit).coerceAtLeast(20f)
        if(previous!=rowHeight && width>0)rebuild()
        val wanted = (topHeight + rowUnits * rowHeight + footerHeight).roundToInt()
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec),resolveSize(wanted,heightMeasureSpec))
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { super.onSizeChanged(w,h,oldw,oldh); if(android.os.Build.VERSION.SDK_INT>=29) { if(bodyCache==null)bodyCache=HardwareKeyCache();bodyCache?.resize(w,h) }; cancelTouches(); rebuild() }
    private fun rebuild() {
        ImePerformance.event(1)
        bodyCache?.invalidate()
        keys.clear()
        flickLabels=emptyList()
        touchDecoder=TouchDecoder(emptyList())
        candidateKeyCount=0
        if(width == 0) return
        sideWidth=if(sideTools)(width*.105f).coerceIn(40f*dp,110f*dp)else 0f
        boardWidth = if(sideTools)width-2*sideWidth else if(landscape && resources.configuration.smallestScreenWidthDp<600)width.toFloat()else min(width.toFloat(), 620f*dp)
        if(preferences.oneHand != OneHand.OFF && resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE) boardWidth *= .82f
        boardLeft = when(if(landscape) OneHand.OFF else preferences.oneHand) { OneHand.LEFT -> 0f; OneHand.RIGHT -> width-boardWidth; else -> (width-boardWidth)/2 }
        fun add(value: String, label: String, x: Float, y: Float, w: Float, h: Float, special: Boolean = false,
            symbols: List<String> = emptyList()) {
            keys.add(DrawKey(value,label,RectF(x,y,x+w,y+h),special,symbols))
        }
        if(mode == LayoutMode.EMOJI) {
            add("SEARCH","Tìm emoji",boardLeft,0f,boardWidth,48f*dp,true)
            categoryOffset=categoryOffset.coerceIn(0f,max(0f,categoryCell*availableGroups.size-boardWidth))
            availableGroups.forEachIndexed { i,id ->
                add("GROUP:$id",categoryGlyphs.getValue(id),boardLeft+i*categoryCell-categoryOffset,48f*dp,categoryCell,categoryHeight,true)
            }
            val start = page*emojiCapacity
            emojiResults.drop(start).take(emojiCapacity).forEachIndexed { i, e ->
                add("EMOJI:$e",e,boardLeft+i%emojiColumns*boardWidth/emojiColumns,topHeight+i/emojiColumns*rowHeight,boardWidth/emojiColumns,rowHeight)
            }
            val bottom = topHeight+4*rowHeight
            val controls=listOf("ABC" to "ABC", "PAGE_PREV" to "Trang trước", "PAGE_NEXT" to "Trang sau", "DELETE" to "Xóa")
            controls.forEachIndexed { i,p -> add(p.first,p.second,boardLeft+i*boardWidth/4,bottom,boardWidth/4,footerHeight,true) }
            ensurePressCapacity()
            return
        }
        var offset = topHeight
        if(conversionStrip) {
            val header=candidateKeys();candidateKeyCount=header.size;keys.addAll(header)
        }
        if(showToolbar) {
            val o=preferences.options
            val tools=buildList {
                if(o.translationToolbar)add("TRANSLATE" to "Dịch văn bản")
                if(o.clipboardEnabled)add("CLIPBOARD" to "Bảng nhớ tạm")
                if(o.voiceEnabled && policy.compose)add("VOICE" to "Nhập bằng giọng nói")
            }
            val toolbarWidth=min(width.toFloat(),620*dp)
            val left=(width-toolbarWidth)/2
            val cell=min(44*unit,toolbarWidth/(editTools.size+tools.size))
            editTools.forEachIndexed { i,(value,label) -> add(value,label,left+i*cell,0f,cell,toolbarHeight) }
            tools.forEachIndexed { i,(value,label) -> add(value,label,left+toolbarWidth-(tools.size-i)*cell,0f,cell,toolbarHeight) }
        }
        if(searching) {
            add("CLOSE_SEARCH","Đóng tìm emoji",boardLeft+boardWidth-48*dp,0f,48*dp,topHeight,true)
            emojiResults.take(8).forEachIndexed { i,e -> add("EMOJI:$e",e,boardLeft+i*boardWidth/8,offset,boardWidth/8,rowHeight) }
            offset += rowHeight
        }
        val layoutRows=KeyboardLayout.rows(mode,policy,preferences.language,preferences,showToolbar)
        graphRowCount=layoutRows.size
        layoutRows.forEachIndexed { row, specs ->
            val keyHeight=if(row==layoutRows.lastIndex)rowHeight*lastRowScale else rowHeight
            val alphaRow=if(alphabetOffset>0)1 else 0
            val inset = if(mode == LayoutMode.LETTERS && row==alphaRow+1) boardWidth*(1f-specs.size.toFloat()/layoutRows[alphaRow].size)/2 else 0f
            val available=boardWidth-2*inset
            val total=specs.sumOf { it.weight.toDouble() }.toFloat()
            var left=boardLeft+inset
            specs.forEach { spec ->
                val keyWidth=available*spec.weight/total
                val label=if(spec.value=="SPACE") if(searching) "tìm emoji" else if(ios26) "" else preferences.language.spaceLabel else spec.label
                if(spec.value!="EMPTY") add(spec.value,label,left,offset+row*rowHeight,keyWidth,keyHeight,
                    spec.value in setOf("SHIFT","DELETE","RETURN","MODE","SYMBOLS","EMOJI"),keySymbols(spec.value))
                left+=keyWidth
            }
        }
        val bottom=offset+(layoutRows.size-1+lastRowScale)*rowHeight
        if(!searching) {
            val tools=buildList {
                if((!showToolbar || sideTools) && !policy.password && !policy.numeric && preferences.options.languageKey)add("LANG" to "Đổi ngôn ngữ")
                if(translationMode)add("CLOSE_TRANSLATION" to "ABC")
                else {
                    if(!showToolbar && policy.compose && !policy.noLearning && preferences.options.translationToolbar)add("TRANSLATE" to "Dịch văn bản")
                    if(!showToolbar && !policy.noLearning && !policy.numeric && preferences.options.clipboardEnabled)add("CLIPBOARD" to "Bảng nhớ tạm")
                    if(hasHandwriting)add("HANDWRITING" to "Viết tay chữ Hán")
                    if(!showToolbar && policy.compose && !policy.noLearning && preferences.options.voiceEnabled)add("VOICE" to "Nhập bằng giọng nói")
                }
            }
            if(sideTools) {
                val (left,right)=tools.partition { it.first in setOf("LANG","TRANSLATE","HANDWRITING") }
                fun addColumn(entries: List<Pair<String,String>>,x: Float) {
                    entries.forEachIndexed { i,(value,label) ->
                        val row=layoutRows.lastIndex-i
                        if(row>=0)add(value,label,x,offset+row*rowHeight,sideWidth,rowHeight,true)
                    }
                }
                addColumn(left,0f);addColumn(right,width-sideWidth)
            } else tools.forEachIndexed {i,(value,label)->
                val x=if(tools.size==1 && value=="LANG")16*unit else if(tools.size==1)boardWidth/2-24*unit else 16*unit+i*(boardWidth-80*unit)/(tools.size-1)
                add(value,label,boardLeft+x,bottom,48*unit,footerHeight,true)
            }
        }
        if(searching) add("ABC","ABC",boardLeft,bottom,48*dp,footerHeight,true)
        if(mode==LayoutMode.LETTERS && !searching)touchDecoder=TouchDecoder(keys.mapNotNull {key -> key.value.singleOrNull()?.takeIf {it.isLetter()}?.let {TouchKey(it,key.bounds.left,key.bounds.top,key.bounds.right,key.bounds.bottom)} },TouchParams.forLanguage(preferences.language))
        refreshFlickLabels()
        ensurePressCapacity()
    }
    private fun ensurePressCapacity(){if(pressedKeys.size<keys.size)pressedKeys=BooleanArray(keys.size)}

    private fun keySymbols(value: String): List<String> {
        if(mode!=LayoutMode.LETTERS || searching || policy.password)return emptyList()
        if(showToolbar && value==".")return listOf(",")
        val options=preferences.options
        if(options.symbolHints) {
            val language=if(policy.email || policy.url)dev.luma.keyboard.engine.InputLanguage.ENGLISH else preferences.language
            return KeyboardLayout.positionSymbols(value,language)
        }
        return if(options.longPressSymbols || options.flickSymbols)listOfNotNull(KeyboardLayout.symbolFor(value)) else emptyList()
    }
    private fun currentSymbol(key: DrawKey)=if(preferences.options.symbolHints && symbolShift)key.symbols.lastOrNull() else key.symbols.firstOrNull()

    override fun onDraw(canvas: Canvas) {
        ImePerformance.event(0)
        val unit=unit;frameUnit=unit
        frameFontScale=keyboardFontScale()
        val dark=dark;val foregroundColor=foregroundColor;val keyColor=keyColor;val specialColor=specialColor
        if(!glass)canvas.drawColor(backgroundColor)
        if(dismissGripHeight>0f) {
            paint.style=Paint.Style.FILL
            paint.color=if(dark)Color.rgb(145,145,151) else Color.rgb(143,147,156)
            val x=boardLeft+boardWidth/2
            val y=dismissGripHeight/2
            canvas.drawRoundRect(x-11*unit,y-unit,x+11*unit,y+unit,unit,unit,paint)
        }
        val font=keyboardTypeface()
        if(drawnTypeface!==font){paint.typeface=font;drawnTypeface=font;lastTextSize=Float.NaN}
        if(graphite && mode!=LayoutMode.EMOJI && !searching)drawGraphiteSeparators(canvas)
        pressedKeys.fill(false)
        var cursor=false
        for(press in presses.values){if(press.index in keys.indices)pressedKeys[press.index]=true;if(press.cursor)cursor=true}
        if(mode==LayoutMode.EMOJI) {
            if(emojiResults.isEmpty()) text(canvas,"Chưa có emoji trong nhóm này",boardLeft+boardWidth/2,topHeight+rowHeight*2,14f,foregroundColor)
        } else if(searching) {
            rect.set(boardLeft+4*dp,4*dp,boardLeft+boardWidth-48*dp,topHeight-4*dp)
            drawSearchField(canvas,rect,query.takeLast(24).ifBlank { "Tìm emoji" })
        }
        else if(conversionStrip && candidates.isEmpty()) text(canvas,preedit.ifBlank { preferences.language.shortLabel },boardLeft+boardWidth/2,(toolbarHeight+topHeight)/2,14f,foregroundColor)
        val cache=bodyCache
        val cached=android.os.Build.VERSION.SDK_INT>=29 && canvas.isHardwareAccelerated && mode==LayoutMode.LETTERS && !searching && !cursor && cache!=null
        if(cached) {
            val variant=if(capsLock)2 else if(shifted)1 else 0
            if(!cache!!.hasLayer(variant)) {
                cache.record(variant) { layer ->
                    for(key in keys)if(key.bounds.top>=topHeight)drawKey(layer,key,false,false)
                }
                ImePerformance.event(3)
            }
            cache.draw(canvas,variant)
        }
        for((index,key) in keys.withIndex()) {
            val header=key.bounds.top<topHeight
            val footer=key.bounds.top>=height-footerHeight-1 || sideTool(key)
            if(!cached || header || (pressedKeys[index] && !footer))drawKey(canvas,key,pressedKeys[index],cursor,shadow=!cached || header)
            if(index==hovered) { paint.style=Paint.Style.STROKE; paint.strokeWidth=2*dp; paint.color=Color.rgb(0,122,255); canvas.drawRect(key.bounds,paint); paint.style=Paint.Style.FILL }
        }
        for(p in presses.values) {
            val key=keys.getOrNull(p.index) ?: continue
            if(p.alternatives.isNotEmpty()) {
                val bubble=alternativeBounds(p)
                paint.color=keyColor; canvas.drawRoundRect(bubble,8*dp,8*dp,paint)
                val cell=bubble.width()/p.alternatives.size
                p.alternatives.forEachIndexed { i,s ->
                    if(i==p.alternativeIndex) { paint.color=Color.rgb(0,122,255); rect.set(bubble.left+i*cell,bubble.top,bubble.left+(i+1)*cell,bubble.bottom); canvas.drawRoundRect(rect,6*dp,6*dp,paint) }
                    text(canvas,if(shifted) s.uppercase() else s,bubble.left+(i+.5f)*cell,bubble.centerY(),23f,if(i==p.alternativeIndex) Color.WHITE else foregroundColor)
                }
            } else if(preferences.preview && !policy.password && key.value.length==1 && !p.cursor && !p.gliding && p.predictionLift==0f && !p.predictionArmed) {
                rect.set(key.bounds.centerX()-25*dp,max(0f,key.bounds.top-48*dp),key.bounds.centerX()+25*dp,key.bounds.top+6*dp)
                paint.color=keyColor; canvas.drawRoundRect(rect,8*dp,8*dp,paint)
                text(canvas,if(shifted) key.upperLabel else key.label,rect.centerX(),rect.centerY(),30f,foregroundColor)
            }
        }
        if(glideStroke.size>1) {
            paint.color=Color.argb(180,0,122,255);paint.style=Paint.Style.STROKE;paint.strokeWidth=3*unit
            iconPath.reset();glideStroke.forEachIndexed { i,p -> val x=boardLeft+p.x*boardWidth/10;val y=topHeight+alphabetOffset+(p.y+.5f)*rowHeight;if(i==0)iconPath.moveTo(x,y)else iconPath.lineTo(x,y) }
            canvas.drawPath(iconPath,paint);paint.style=Paint.Style.FILL
        }
        if(showFlickWords && !cursor)drawFlickWords(canvas)
    }
    private fun keyboardFontScale()=if(preferences.options.systemFontSize)min(1.3f,resources.configuration.fontScale) else preferences.options.fontSize/100f
    private fun keyboardTypeface()=when(preferences.options.font) {
        "Hệ thống" -> Typeface.DEFAULT
        "Serif" -> Typeface.SERIF
        "Monospace" -> Typeface.MONOSPACE
        else -> if(graphite)graphiteKeyTypeface else labelTypeface
    }

    private fun flickText(suggestion: FlickWord)=when {
        suggestion.email!=null -> suggestion.word
        capsLock -> suggestion.word.uppercase(Locale.ROOT)
        shifted -> suggestion.word.replaceFirstChar { it.titlecase(Locale.ROOT) }
        else -> suggestion.word
    }

    private fun drawFlickWords(canvas: Canvas) {
        val active=presses.values.firstOrNull { it.predictionLift>0f && it.prediction!=null }
        val activeLabel=active?.prediction
        val launched=flyingWord
        for(label in flickLabels) {
            if(label.suggestion==activeLabel?.suggestion || label.suggestion==launched?.label?.suggestion)continue
            val b=label.bounds
            drawOutlinedWord(canvas,label,label.x,label.y)
            if(label.suggestion.alternatives.isNotEmpty() || label.width>b.width()-4*unit) {
                paint.color=if(graphite) 0xff747477.toInt() else if(dark) 0xffb7d8f7.toInt() else 0xff315d81.toInt()
                val y=label.y+label.size*.68f
                val marks=if(label.suggestion.alternatives.isEmpty())1 else min(4,1+label.suggestion.alternatives.size)
                repeat(marks) { index ->
                    val center=b.centerX()+(index-(marks-1)/2f)*3.3f*unit
                    canvas.drawCircle(center,y+unit,.75f*unit,paint)
                }
            }
        }
        if(active!=null && activeLabel!=null) {
            val scale=flickScale(activeLabel,active.predictionLift)
            drawOutlinedWord(canvas,activeLabel,flickX(activeLabel,active.x-active.startX,scale),
                flickY(activeLabel,active.predictionLift),scale,reveal=flickProgress(active.predictionLift))
        }
        val progress=flight?.animatedFraction ?: 1f
        if(launched!=null && progress<1f) {
            val lift=launched.y+launched.label.size
            val travel=1f-(1f-progress)*(1f-progress)
            val alpha=1f-((progress-.4f)/.6f).coerceIn(0f,1f)
            val height=launched.label.size
            val y=max(height*.62f,launched.y-lift*travel)
            val scale=launched.scale*(1f+.08f*travel)
            drawOutlinedWord(canvas,launched.label,flickX(launched.label,(launched.x-launched.label.x)/.28f,scale),
                y,scale,alpha,reveal=1f)
        }
    }

    private fun flickY(label: FlickLabel,lift: Float) =
        max(label.size*.66f,label.y-(lift-touchSlop).coerceAtLeast(0f)*.9f)

    private fun flickProgress(lift: Float)=((lift-touchSlop)/(flickThreshold-touchSlop)).coerceIn(0f,1f)
    private fun flickScale(label: FlickLabel,lift: Float)=
        min(1f+.12f*flickProgress(lift),(boardWidth-8*unit)/label.width).coerceAtLeast(1f)

    private fun flickX(label: FlickLabel,dx: Float,scale: Float): Float {
        val half=label.width*scale/2
        val right=boardLeft+boardWidth-half
        return (label.x+dx*.28f).coerceIn(min(boardLeft+half,right),right)
    }

    private fun drawOutlinedWord(canvas: Canvas,label: FlickLabel,x: Float,y: Float,scale: Float=1f,alpha: Float=1f,reveal: Float=0f) {
        val opacity=(alpha*255).roundToInt() shl 24
        val dim=if(graphite) 0xffa7a9af.toInt() else if(dark) 0xffa0b8ce.toInt() else 0xff506f8a.toInt()
        val bright=if(graphite) 0xfff3f4f6.toInt() else if(dark) 0xffe5f1ff.toInt() else 0xff153653.toInt()
        val fill=ColorUtils.blendARGB(dim,bright,if(label.suggestion.emphasized)1f else reveal)
        val outline=if(graphite) backgroundColor else if(dark) 0xff101319.toInt() else 0xfff8fafc.toInt()
        flickPaint.textSize=label.size*scale
        flickPaint.isFakeBoldText=label.suggestion.emphasized
        flickPaint.strokeWidth=2.35f*unit
        val baseline=y+label.baseline*scale
        flickPaint.style=Paint.Style.STROKE
        flickPaint.color=(outline and 0x00ffffff) or opacity
        canvas.drawText(label.text,x,baseline,flickPaint)
        flickPaint.style=Paint.Style.FILL
        flickPaint.color=(fill and 0x00ffffff) or opacity
        canvas.drawText(label.text,x,baseline,flickPaint)
        val prefixEdge=label.prefixEdge
        if(prefixEdge!=null && reveal<1f) {
            // Clip the same shaped run so the two colors keep their original kerning.
            canvas.save()
            canvas.clipRect(0f,y-label.size*scale,x+prefixEdge*scale,y+label.size*scale)
            flickPaint.color=(bright and 0x00ffffff) or opacity
            canvas.drawText(label.text,x,baseline,flickPaint)
            canvas.restore()
        }
    }

    private fun animateAcceptedWord(label: FlickLabel,press: Press,releaseX: Float,releaseTime: Long) {
        if(android.os.Build.VERSION.SDK_INT>=26 && !ValueAnimator.areAnimatorsEnabled())return
        flight?.cancel()
        val scale=flickScale(label,press.predictionLift)
        val start=FlyingWord(label,flickX(label,releaseX-press.startX,scale),flickY(label,press.predictionLift),scale)
        val speed=if(releaseTime-press.motionTime<=72)press.predictionVelocity else 0f
        flyingWord=start
        flight=ValueAnimator.ofFloat(0f,1f).apply {
            duration=((start.y+label.size)/max(.38f*dp,speed*.58f)).roundToLong()
                .coerceIn(if(label.y<=topHeight+unit)180L else 115L,245L)
            interpolator=LinearInterpolator()
            addUpdateListener {
                if(it.animatedFraction>=1f){flyingWord=null;flight=null}
                postInvalidateOnAnimation()
            }
            start()
        }
    }

    private var graphRowCount=0
    private fun drawGraphiteSeparators(canvas: Canvas) {
        val left=boardLeft+7*unit
        val right=boardLeft+boardWidth-7*unit
        if(right<=left)return
        paint.style=Paint.Style.FILL
        val first=if(topHeight>0f)0 else 1
        val last=graphRowCount-1
        val thickness=3.8f*unit
        val radius=1.15f*unit
        for(row in first..last) {
            val y=topHeight+row*rowHeight-thickness/2
            paint.color=0xff25292f.toInt()
            canvas.drawRoundRect(left,y+unit,right,y+thickness+1.25f*unit,radius,radius,paint)
            railMatrix.setScale(1f,thickness)
            railMatrix.postTranslate(0f,y)
            graphiteRail.setLocalMatrix(railMatrix)
            paint.shader=graphiteRail
            paint.color=Color.WHITE
            canvas.drawRoundRect(left,y,right,y+thickness,radius,radius,paint)
            paint.shader=null
        }
    }
    private fun drawKey(canvas: Canvas,key: DrawKey,pressed: Boolean,cursor: Boolean,shadow: Boolean=true) {
        val unit=frameUnit;val dark=dark;val foregroundColor=foregroundColor
        val footer=key.bounds.top>=height-footerHeight-1 || sideTool(key)
        val emoji=key.value.startsWith("EMOJI:")
        val header=key.bounds.top<topHeight
        if(key.value.startsWith("GROUP:")) {
            canvas.save();canvas.clipRect(boardLeft,48f*dp,boardLeft+boardWidth,topHeight)
            val selected=key.value=="GROUP:$group"
            if(selected) {
                rect.set(key.bounds);rect.inset(3*dp,3*dp)
                paint.color=if(dark)Color.rgb(76,76,82)else Color.rgb(190,196,208)
                canvas.drawRoundRect(rect,10*dp,10*dp,paint)
            }
            text(canvas,key.label,key.bounds.centerX(),key.bounds.centerY(),22.5f,if(selected)Color.rgb(0,122,255)else foregroundColor)
            canvas.restore();return
        }
        if(key.value=="SEARCH" && mode==LayoutMode.EMOJI) {
            rect.set(key.bounds);rect.inset(4*dp,4*dp)
            drawSearchField(canvas,rect,query.ifBlank { "Tìm emoji" })
            return
        }
        if(!footer && !emoji && !header) {
            val gap=(if(graphite)1f else 3f)*unit
            val extra=(100-preferences.keyScale.coerceIn(70,115))*.08f*unit
            val verticalGap=preferences.verticalGap.coerceIn(2,12)*unit
            rect.set(key.bounds)
            rect.inset(min(key.bounds.width()*.25f,max(dp,gap+extra)),
                min(key.bounds.height()*.22f,if(graphite)max(3.3f*unit,verticalGap*.58f) else verticalGap))
            if(graphite) {
                drawGraphiteFace(canvas,pressed)
                if(key.value=="SHIFT" && shifted) {
                    paint.color=if(capsLock)0xff2e5178.toInt() else 0xff26394f.toInt()
                    canvas.drawRoundRect(rect,4f*unit,4f*unit,paint)
                    paint.color=0xff91caff.toInt()
                    canvas.drawRoundRect(rect.left+3f*unit,rect.bottom-3f*unit,rect.right-3f*unit,
                        rect.bottom-1.5f*unit,unit,unit,paint)
                }
            } else {
                paint.color=Color.argb(if(dark) 105 else 65,0,0,0)
                val shadowOffset=max(1f,unit*.45f)
                val radius=(if(ios26)8.5f else 5f)*unit
                if(shadow && !ios26)canvas.drawRoundRect(rect.left,rect.top+shadowOffset,rect.right,rect.bottom+shadowOffset,radius,radius,paint)
                val action=key.value=="RETURN" && !(ios26 && policy.actionLabel=="return" && !searching)
                paint.color=when {
                    pressed && action -> Color.rgb(0,92,200)
                    pressed -> if(dark) Color.rgb(150,150,157) else Color.rgb(184,190,200)
                    action -> Color.rgb(0,122,255)
                    key.value=="SHIFT" && shifted -> Color.WHITE
                    key.special -> specialColor
                    else -> keyColor
                }
                canvas.drawRoundRect(rect,radius,radius,paint)
            }
        }
        if(cursor && !footer && !header) return
        val letter=key.value.singleOrNull()?.isLetter()==true
        val label=if(key.value.length==1 && (shifted || graphite && letter)) key.upperLabel else key.label
        val toolbarKey=key.bounds.top<toolbarHeight
        val icon=(key.value in iconKeys && (key.value!="RETURN" || policy.actionLabel=="return")) || toolbarKey ||
            (graphite && !searching && key.value=="SPACE")
        val labelColor=if(graphite)foregroundColor else if(key.value=="RETURN" && !(ios26 && policy.actionLabel=="return" && !searching)) Color.WHITE else if(key.value=="SHIFT" && shifted) Color.BLACK else foregroundColor
        canvas.save();if(header)canvas.clipRect(key.bounds.left+4*unit,key.bounds.top,key.bounds.right-4*unit,key.bounds.bottom)
        if(key.value=="RETURN" && (policy.actionLabel=="search" || searching)) icon(canvas,"SEARCH",key.bounds.centerX(),key.bounds.centerY(),Color.WHITE)
        else if(icon) {
            if(toolbarKey) {
                val scale=if(key.value=="EMOJI").87f else .67f
                canvas.scale(scale,scale,key.bounds.centerX(),key.bounds.centerY())
            }
            val color=when {
                !isKeyEnabled(key.value) -> (labelColor and 0x00ffffff) or 0x5a000000
                graphite && toolbarKey -> if(pressed) Color.WHITE else 0xffbcbcc0.toInt()
                key.value=="EDIT_COPY" || key.value=="EDIT_PASTE" || (toolbarKey && pressed) ->
                    if(dark)Color.rgb(140,196,255) else Color.rgb(0,91,192)
                else -> labelColor
            }
            icon(canvas,key.value,key.bounds.centerX(),key.bounds.centerY(),color,toolbarKey)
        }
        else {
            val size=when {
                emoji -> 29f
                key.value.startsWith("CANDIDATE:") -> 18f
                graphite && key.value.length==1 -> 21f
                key.value.length==1 -> 22.5f
                else -> 15f
            }
            text(canvas,label,key.bounds.centerX(),key.bounds.centerY(),size,labelColor,key.bounds.width()-6*dp,key.bounds.height()*.72f)
        }
        canvas.restore()
        currentSymbol(key)?.let {
            text(canvas,it,key.bounds.right-10*unit,key.bounds.top+min(key.bounds.height()*.27f,13*unit),9f,foregroundColor)
        }
    }
    private fun drawGraphiteFace(canvas: Canvas,pressed: Boolean) {
        val u=frameUnit
        val radius=3.3f*u
        val drop=(if(pressed).55f else 1.6f)*u
        val left=rect.left+.25f*u
        val right=rect.right-.25f*u
        val top=rect.top+(if(pressed)1.4f else .35f)*u
        val bottom=rect.bottom-drop
        paint.style=Paint.Style.FILL
        paint.color=0xff0c0c0e.toInt()
        canvas.drawRoundRect(rect,radius,radius,paint)
        if(pressed)paint.color=0xff292a2e.toInt() else {
            faceMatrix.setScale(1f,bottom-top)
            faceMatrix.postTranslate(0f,top)
            graphiteFace.setLocalMatrix(faceMatrix)
            paint.shader=graphiteFace
            paint.color=Color.WHITE
        }
        canvas.drawRoundRect(left,top,right,bottom,radius,radius,paint)
        paint.shader=null
        paint.style=Paint.Style.STROKE
        paint.strokeWidth=max(1f,.55f*u)
        paint.color=if(pressed)0xff303135.toInt() else 0xff1b1b1e.toInt()
        canvas.drawRoundRect(left,top,right,bottom,radius,radius,paint)
        if(!pressed) {
            paint.color=0xff2c2c30.toInt()
            iconPath.rewind()
            iconPath.moveTo(left+.8f*u,top+2.9f*u)
            iconPath.quadTo(left+1.2f*u,top+.8f*u,left+3.8f*u,top+.8f*u)
            iconPath.lineTo(right-3.8f*u,top+.8f*u)
            iconPath.quadTo(right-1.2f*u,top+.8f*u,right-.8f*u,top+2.9f*u)
            canvas.drawPath(iconPath,paint)
        }
        paint.style=Paint.Style.FILL
    }
    private fun drawSearchField(canvas: Canvas,bounds: RectF,label: String) {
        paint.color=specialColor;canvas.drawRoundRect(bounds,10*dp,10*dp,paint)
        icon(canvas,"SEARCH",bounds.left+20*dp,bounds.centerY(),foregroundColor)
        canvas.save();canvas.clipRect(bounds.left+38*dp,bounds.top,bounds.right-8*dp,bounds.bottom)
        text(canvas,label,(bounds.left+38*dp+bounds.right-8*dp)/2,bounds.centerY(),15f,foregroundColor)
        canvas.restore()
    }
    private fun text(c: Canvas,s: String,x: Float,y: Float,size: Float,color: Int,maxWidth: Float=Float.MAX_VALUE,maxHeight: Float=Float.MAX_VALUE) {
        paint.style=Paint.Style.FILL; paint.color=color; paint.textAlign=Paint.Align.CENTER
        var pixels=min(maxHeight,size*frameUnit*frameFontScale*(if(size==29f)preferences.options.emojiSize/100f else 1f))
        paint.textSize=pixels
        val width=paint.measureText(s)
        if(width>maxWidth && width>0)pixels*=maxWidth.coerceAtLeast(1f)/width
        if(paint.textSize!=pixels)paint.textSize=pixels
        if(pixels!=lastTextSize){lastTextSize=pixels;lastTextOffset=-(paint.ascent()+paint.descent())/2}
        c.drawText(s,x,y+lastTextOffset,paint)
    }
    private fun icon(c: Canvas,name: String,x: Float,y: Float,color: Int,compact: Boolean=false) {
        c.save(); c.translate(x,y); c.scale(frameUnit,frameUnit)
        val scale=when(name) { "SHIFT","DELETE"->.85f;"EMOJI"->.9f;"LANG"->1.18f;else->1f }
        c.scale(scale,scale)
        paint.style=Paint.Style.STROKE; paint.strokeWidth=if(compact)1.55f else 1.5f; paint.color=color; paint.strokeCap=Paint.Cap.ROUND; paint.strokeJoin=Paint.Join.ROUND
        iconPath.reset()
        if(graphite && drawGraphiteControl(c,name)) {
            paint.style=Paint.Style.FILL
            c.restore()
            return
        }
        when(name) {
            "SHIFT" -> { iconPath.moveTo(-10f,1f);iconPath.lineTo(0f,-10f);iconPath.lineTo(10f,1f);iconPath.lineTo(5f,1f);iconPath.lineTo(5f,10f);iconPath.lineTo(-5f,10f);iconPath.lineTo(-5f,1f);iconPath.close(); if(shifted) paint.style=Paint.Style.FILL; c.drawPath(iconPath,paint); if(capsLock) c.drawLine(-5f,14f,5f,14f,paint) }
            "DELETE" -> { iconPath.moveTo(-12f,0f);iconPath.lineTo(-5f,-9f);iconPath.lineTo(12f,-9f);iconPath.lineTo(12f,9f);iconPath.lineTo(-5f,9f);iconPath.close();c.drawPath(iconPath,paint);c.drawLine(-2f,-4f,6f,4f,paint);c.drawLine(-2f,4f,6f,-4f,paint) }
            "RETURN" -> { iconPath.moveTo(9f,-7f);iconPath.lineTo(9f,1f);iconPath.lineTo(-9f,1f);iconPath.moveTo(-4f,-4f);iconPath.lineTo(-9f,1f);iconPath.lineTo(-4f,6f);c.drawPath(iconPath,paint) }
            "SEARCH" -> { c.drawCircle(-2f,-2f,7f,paint);c.drawLine(3f,3f,10f,10f,paint) }
            "CLOSE_SEARCH" -> { c.drawLine(-6f,-6f,6f,6f,paint);c.drawLine(6f,-6f,-6f,6f,paint) }
            "HANDWRITING" -> { iconPath.moveTo(-8f,5f);iconPath.lineTo(4f,-9f);iconPath.lineTo(10f,-3f);iconPath.lineTo(-3f,10f);iconPath.lineTo(-10f,12f);iconPath.close();c.drawPath(iconPath,paint);c.drawLine(2f,-7f,8f,-1f,paint) }
            "CLIPBOARD" -> {
                c.drawCircle(0f,0f,10.5f,paint)
                iconPath.moveTo(0f,-5.5f);iconPath.lineTo(0f,0f);iconPath.lineTo(4.5f,2.5f)
                c.drawPath(iconPath,paint)
            }
            "VOICE" -> {
                c.drawRoundRect(-3.4f,-11.5f,3.4f,2.3f,3.4f,3.4f,paint)
                iconPath.moveTo(-7f,-1f);iconPath.cubicTo(-7f,8.5f,7f,8.5f,7f,-1f);c.drawPath(iconPath,paint)
                c.drawLine(0f,6.2f,0f,11.7f,paint);c.drawLine(-4f,11.7f,4f,11.7f,paint)
            }
            "TRANSLATE" -> { c.drawLine(-12f,-10f,2f,-10f,paint);c.drawLine(-5f,-14f,-5f,-10f,paint);c.drawLine(-1f,-10f,-9f,2f,paint);c.drawLine(-10f,-7f,0f,2f,paint);c.drawLine(0f,12f,7f,-5f,paint);c.drawLine(7f,-5f,14f,12f,paint);c.drawLine(3f,6f,11f,6f,paint) }
            "EMOJI" -> {
                c.drawCircle(0f,0f,10.5f,paint)
                iconPath.moveTo(-5.2f,2f);iconPath.cubicTo(-3f,6f,3f,6f,5.2f,2f);c.drawPath(iconPath,paint)
                paint.style=Paint.Style.FILL;c.drawCircle(-3.4f,-3f,1.05f,paint);c.drawCircle(3.4f,-3f,1.05f,paint)
            }
            "LANG" -> { c.drawCircle(0f,0f,11f,paint);c.drawOval(-5f,-11f,5f,11f,paint);c.drawLine(-11f,0f,11f,0f,paint);c.drawLine(-9f,-5f,9f,-5f,paint);c.drawLine(-9f,5f,9f,5f,paint) }
            "EDIT_COPY" -> {
                iconPath.moveTo(-5f,-8f);iconPath.lineTo(-5f,-10f);iconPath.quadTo(-5f,-12f,-3f,-12f)
                iconPath.lineTo(4f,-12f);iconPath.lineTo(10f,-6f);iconPath.lineTo(10f,5f)
                iconPath.quadTo(10f,7f,8f,7f);iconPath.lineTo(5f,7f)
                iconPath.moveTo(4f,-12f);iconPath.lineTo(4f,-8f);iconPath.quadTo(4f,-6f,6f,-6f);iconPath.lineTo(10f,-6f)
                iconPath.moveTo(-8f,-7f);iconPath.lineTo(-1f,-7f);iconPath.lineTo(5f,-1f);iconPath.lineTo(5f,10f)
                iconPath.quadTo(5f,12f,3f,12f);iconPath.lineTo(-8f,12f);iconPath.quadTo(-10f,12f,-10f,10f)
                iconPath.lineTo(-10f,-5f);iconPath.quadTo(-10f,-7f,-8f,-7f);iconPath.close()
                iconPath.moveTo(-1f,-7f);iconPath.lineTo(-1f,-3f);iconPath.quadTo(-1f,-1f,1f,-1f);iconPath.lineTo(5f,-1f)
                c.drawPath(iconPath,paint)
            }
            "EDIT_PASTE" -> {
                iconPath.moveTo(5f,6f);iconPath.lineTo(8f,6f);iconPath.quadTo(10f,6f,10f,4f)
                iconPath.lineTo(10f,-10f);iconPath.quadTo(10f,-12f,8f,-12f);iconPath.lineTo(-3f,-12f)
                iconPath.quadTo(-5f,-12f,-5f,-10f);iconPath.lineTo(-5f,-6f)
                iconPath.moveTo(-8f,-6f);iconPath.lineTo(-2f,-6f);iconPath.lineTo(5f,1f);iconPath.lineTo(5f,10f)
                iconPath.quadTo(5f,12f,3f,12f);iconPath.lineTo(-8f,12f);iconPath.quadTo(-10f,12f,-10f,10f)
                iconPath.lineTo(-10f,-4f);iconPath.quadTo(-10f,-6f,-8f,-6f);iconPath.close()
                iconPath.moveTo(-2f,-6f);iconPath.lineTo(-2f,-1f);iconPath.quadTo(-2f,1f,0f,1f);iconPath.lineTo(5f,1f)
                c.drawPath(iconPath,paint);c.drawLine(0f,-8f,5f,-8f,paint)
            }
            "EDIT_UNDO","EDIT_REDO" -> {
                if(name=="EDIT_REDO")c.scale(-1f,1f)
                iconPath.moveTo(-10f,-2.5f);iconPath.lineTo(2f,-2.5f)
                iconPath.cubicTo(13f,-2.5f,12f,10f,2f,10f);iconPath.lineTo(-2f,10f)
                iconPath.moveTo(-3.5f,-9f);iconPath.lineTo(-10f,-2.5f);iconPath.lineTo(-3.5f,4f)
                c.drawPath(iconPath,paint)
            }
            "SETTINGS" -> { c.drawCircle(0f,0f,8f,paint);c.drawCircle(0f,0f,3f,paint);for(i in 0..7) { c.save();c.rotate(i*45f);c.drawLine(0f,-8f,0f,-12f,paint);c.restore() } }
            else -> { val direction=if(name.endsWith("PREV")) -1 else 1;c.drawLine(-4f*direction,-7f,4f*direction,0f,paint);c.drawLine(4f*direction,0f,-4f*direction,7f,paint) }
        }
        paint.style=Paint.Style.FILL;c.restore()
    }
    private fun drawGraphiteControl(canvas: Canvas,name: String): Boolean {
        when(name) {
            "SPACE" -> {
                paint.strokeWidth=1.3f
                paint.strokeCap=Paint.Cap.BUTT
                paint.strokeJoin=Paint.Join.MITER
                iconPath.moveTo(-30f,-2f)
                iconPath.lineTo(-30f,1.9f)
                iconPath.lineTo(30f,1.9f)
                iconPath.lineTo(30f,-2f)
                canvas.drawPath(iconPath,paint)
            }
            "RETURN" -> {
                paint.style=Paint.Style.FILL
                iconPath.moveTo(-16f,0f)
                iconPath.lineTo(-6.3f,-6.8f)
                iconPath.lineTo(-6.3f,-.8f)
                iconPath.lineTo(14.3f,-.8f)
                iconPath.lineTo(14.3f,-5.3f)
                iconPath.lineTo(15.9f,-5.3f)
                iconPath.lineTo(15.9f,.8f)
                iconPath.lineTo(-6.3f,.8f)
                iconPath.lineTo(-6.3f,6.8f)
                iconPath.close()
                canvas.drawPath(iconPath,paint)
            }
            "SHIFT" -> {
                paint.style=Paint.Style.FILL
                iconPath.moveTo(0f,-7.9f)
                iconPath.lineTo(10.6f,1.9f)
                iconPath.lineTo(4.5f,1.9f)
                iconPath.lineTo(4.5f,6.4f)
                iconPath.lineTo(-4.5f,6.4f)
                iconPath.lineTo(-4.5f,1.9f)
                iconPath.lineTo(-10.6f,1.9f)
                iconPath.close()
                canvas.drawPath(iconPath,paint)
                if(shifted)canvas.drawRoundRect(-4.5f,8.4f,4.5f,if(capsLock)11.4f else 9.9f,.7f,.7f,paint)
            }
            "DELETE" -> {
                paint.style=Paint.Style.FILL
                iconPath.moveTo(-13.5f,0f)
                iconPath.lineTo(-6.5f,-6.7f)
                iconPath.lineTo(10.5f,-6.7f)
                iconPath.quadTo(12.2f,-6.7f,12.2f,-5f)
                iconPath.lineTo(12.2f,5f)
                iconPath.quadTo(12.2f,6.7f,10.5f,6.7f)
                iconPath.lineTo(-6.5f,6.7f)
                iconPath.close()
                canvas.drawPath(iconPath,paint)
                paint.style=Paint.Style.STROKE
                paint.color=keyColor
                paint.strokeWidth=1.85f
                canvas.drawLine(-.6f,-3.6f,5.6f,3.6f,paint)
                canvas.drawLine(-.6f,3.6f,5.6f,-3.6f,paint)
            }
            "EMOJI" -> {
                paint.style=Paint.Style.FILL
                canvas.drawCircle(0f,0f,9.4f,paint)
                paint.color=keyColor
                canvas.drawCircle(-3.15f,-2.5f,1.2f,paint)
                canvas.drawCircle(3.15f,-2.5f,1.2f,paint)
                paint.style=Paint.Style.STROKE
                paint.strokeWidth=1.55f
                canvas.drawArc(-4.65f,-.6f,4.65f,5.1f,22f,136f,false,paint)
            }
            else -> return false
        }
        return true
    }
    private fun hit(x: Float,y: Float) = keys.indexOfFirst { it.bounds.contains(x,y) }
    private fun hitTap(x: Float,y: Float,physical: Int): Int {
        if(mode!=LayoutMode.LETTERS || searching || !preferences.options.smartTouch || preferences.language.glideTag==null || !policy.smartTyping || policy.noLearning)return physical
        val letter=keys.getOrNull(physical)?.value?.singleOrNull()?.takeIf {it.isLetter()} ?: return physical
        val decoded=touchDecoder.resolve(x,y,letter,touchPriorSource?.invoke() ?: touchPriors)
        return if(decoded==letter)physical else keys.indexOfFirst {it.value.singleOrNull()==decoded}.takeIf {it>=0} ?: physical
    }
    private fun alternativeBounds(p: Press): RectF {
        val key=keys.getOrNull(p.index) ?: return RectF()
        val w=min(width.toFloat(),p.alternatives.size*40*dp)
        val left=(key.bounds.centerX()-20*dp).coerceIn(0f,max(0f,width-w))
        return RectF(left,max(0f,key.bounds.top-50*dp),left+w,max(0f,key.bounds.top-50*dp)+48*dp)
    }
    private fun upwardDistance(p: Press,x: Float,y: Float): Float {
        val lift=p.startY-y
        return if(lift>0f && abs(x-p.startX)<=lift*.65f)lift else 0f
    }

    private fun trackPrediction(p: Press,x: Float,y: Float): Boolean {
        if(p.prediction==null || p.gliding || p.flicked || p.handled || !showFlickWords)return false
        val lift=upwardDistance(p,x,y)
        val tracking=p.predictionArmed || lift>touchSlop
        p.predictionLift=if(tracking)lift else 0f
        if(tracking) {
            p.job?.let(handler::removeCallbacks)
            if(lift>=flickThreshold)p.predictionArmed=true
        }
        return tracking
    }

    private fun finishPrediction(p: Press,x: Float,y: Float,eventTime: Long): Boolean {
        val label=p.prediction ?: return false
        val tracking=trackPrediction(p,x,y)
        if(!p.predictionArmed)return tracking
        if(showFlickWords && p.predictionLift>=flickThreshold && label.suggestion in flickWords) {
            if(onFlickWord(label.suggestion))animateAcceptedWord(label,p,x,eventTime)
        }
        return true
    }
    private fun downwardDistance(p: Press,x: Float,y: Float): Float {
        val distance=y-p.startY
        return if(distance>0f && abs(x-p.startX)<distance*.6f)distance else 0f
    }
    private fun trackSymbol(p: Press,x: Float,y: Float): Boolean {
        if(p.symbol==null || p.gliding || p.handled || p.predictionArmed)return false
        val distance=downwardDistance(p,x,y)
        if(distance>=preferences.options.flickThreshold*dp)p.flicked=true
        val tracking=p.flicked || distance>touchSlop
        if(tracking)p.job?.let(handler::removeCallbacks)
        return tracking
    }
    private fun finishSymbol(p: Press,x: Float,y: Float): Boolean {
        if(!trackSymbol(p,x,y))return false
        if(p.flicked && downwardDistance(p,x,y)>=preferences.options.flickThreshold*dp)activate("LITERAL:${p.symbol}")
        return true
    }
    private fun isLanguageSwipe(p: Press,x: Float,y: Float): Boolean {
        val distance=abs(x-p.startX)
        return p.origin=="SPACE" && showToolbar && preferences.options.languageKey &&
            distance>=36*dp && abs(y-p.startY)<distance*.5f
    }
    private fun canOpenEmojiFromAt(value: String)=value=="@" && preferences.options.atKeyInsteadOfEmoji &&
        preferences.options.emojiKey && policy.compose && mode==LayoutMode.LETTERS && !searching

    private fun handleHeaderDrag(event: MotionEvent): Boolean {
        if(event.actionMasked==MotionEvent.ACTION_DOWN) {
            val end=if(mode==LayoutMode.EMOJI)48f*dp else topHeight
            headerDrag=if(preferences.options.swipeToDismiss && !translationMode && event.y>=0 && event.y<end)
                HeaderDrag(event.x,event.y) else null
            return false
        }
        val drag=headerDrag ?: return false
        if(event.actionMasked==MotionEvent.ACTION_CANCEL || event.actionMasked==MotionEvent.ACTION_POINTER_DOWN) {
            headerDrag=null
            return false
        }
        val dx=event.x-drag.x;val dy=event.y-drag.y
        if(!drag.moved && hypot(dx,dy)>touchSlop) {
            drag.moved=true
            cancelTouches(clearHeader=false)
        }
        if(event.actionMasked==MotionEvent.ACTION_UP) {
            headerDrag=null
            if(drag.moved && preferences.options.swipeToDismiss && dy>=36*dp && abs(dx)<=dy*.65f)onDismissRequested()
        }
        return drag.moved
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if(handleHeaderDrag(event))return true
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN -> {
                val i=event.actionIndex;val physical=hit(event.getX(i),event.getY(i));if(physical<0)return true
                if(!isKeyEnabled(keys[physical].value) || presses.values.any { it.cursor || it.alternatives.isNotEmpty() || it.gliding || it.flicked || it.languageSwipe || it.predictionLift>0f || it.predictionArmed }) return true
                // Rollover preserves key-down order when thumbs overlap and lift in reverse order.
                for(previous in presses.values) {
                    if(!previous.handled) {
                        if(previous.selectedValue.isNotEmpty()) activate(previous.selectedValue)
                        previous.handled=true;previous.job?.let(handler::removeCallbacks)
                    }
                }
                val index=hitTap(event.getX(i),event.getY(i),physical)
                val physicalKey=keys[physical]
                val prediction=if(showFlickWords && presses.isEmpty())flickLabels.firstOrNull { it.bounds===physicalKey.bounds } else null
                val symbol=if(preferences.options.symbolHints || preferences.options.flickSymbols)currentSymbol(physicalKey) else null
                val p=Press(index,event.getX(i),event.getY(i),event.getX(i),event.getY(i),origin=keys[index].value,prediction=prediction,symbol=symbol,motionTime=event.eventTime); val id=event.getPointerId(i)
                glideStroke.clear()
                presses[id]=p; onFeedback()
                if(keys[index].value=="DELETE") { activate("DELETE");p.handled=true }
                scheduleLongPress(id,p)
            }
            MotionEvent.ACTION_MOVE -> {
                for(i in 0 until event.pointerCount) {
                    val p=presses[event.getPointerId(i)] ?: continue
                    val x=event.getX(i);val y=event.getY(i)
                    if(mode==LayoutMode.EMOJI && p.origin.startsWith("GROUP:") && (p.categoryDrag || abs(x-p.startX)>touchSlop)) {
                        p.categoryDrag=true;p.handled=true;p.job?.let(handler::removeCallbacks)
                        categoryOffset=(categoryOffset-(x-p.x)).coerceIn(0f,max(0f,categoryCell*availableGroups.size-boardWidth))
                        rebuild();p.index=keys.indexOfFirst {it.value==p.origin}
                    } else if(p.cursor) {
                        val motion=p.motion ?: TrackpadMotion().also { p.motion=it;p.lastX=x;p.lastTime=event.eventTime }
                        val steps=motion.steps((x-p.lastX)/dp,event.eventTime-p.lastTime)
                        p.lastX=x;p.lastTime=event.eventTime
                        if(steps!=0) onKey("CURSOR:$steps")
                    } else if(p.origin=="SPACE" && !searching && !p.handled && !p.languageSwipe && !isLanguageSwipe(p,x,y) && abs(x-p.startX)>max(touchSlop.toFloat(),14*dp) && abs(x-p.startX)>abs(y-p.startY)*1.5f) {
                        // A clear horizontal slide on Space enters the trackpad immediately; no space is typed.
                        startTrackpad(p);p.lastX=x;p.lastTime=event.eventTime;p.motion=TrackpadMotion()
                    } else if(p.alternatives.isNotEmpty()) {
                        val b=alternativeBounds(p);p.alternativeIndex=((x-b.left)/(b.width()/p.alternatives.size)).toInt().coerceIn(0,p.alternatives.lastIndex)
                    } else if(p.languageSwipe || isLanguageSwipe(p,x,y)) {
                        p.languageSwipe=true;p.job?.let(handler::removeCallbacks)
                    } else if(trackPrediction(p,x,y)) {
                        val elapsed=event.eventTime-p.motionTime
                        if(elapsed>0) {
                            p.predictionVelocity=(p.predictionVelocity+(p.y-y)/elapsed)*.5f
                        }
                    } else if(trackSymbol(p,x,y)) {
                        // Keep a vertical downward stroke distinct from glide typing.
                    } else if(preferences.glide && preferences.language.glideTag!=null && mode==LayoutMode.LETTERS && policy.smartTyping && !searching && presses.size==1 && p.origin.singleOrNull()?.isLetter()==true && (p.gliding || hypot(x-p.startX,y-p.startY)>18*dp)) {
                        if(!p.gliding) { p.gliding=true;p.handled=true;p.job?.let(handler::removeCallbacks);glideStroke.add(StrokePoint((p.startX-boardLeft)*10/boardWidth,(p.startY-topHeight-alphabetOffset)/rowHeight-.5f)) }
                        if(glideStroke.size<256)glideStroke.add(StrokePoint((x-boardLeft)*10/boardWidth,(y-topHeight-alphabetOffset)/rowHeight-.5f))
                    } else if(hypot(x-p.startX,y-p.startY)>touchSlop) {
                        val next=hit(x,y)
                        if(next!=p.index) { p.job?.let(handler::removeCallbacks);p.index=next;p.selectedValue=keys.getOrNull(next)?.value ?: "" }
                    }
                    if(!p.cursor) p.x=x
                    p.y=y
                    p.motionTime=event.eventTime
                }
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP -> {
                val id=event.getPointerId(event.actionIndex);val p=presses.remove(id)
                p?.job?.let(handler::removeCallbacks)
                if(p?.gliding==true) { onGlide(glideStroke.toList());glideStroke.clear() }
                if(p?.cursor==true) onKey("CURSOR_END")
                if(p!=null && !p.cursor && !p.handled) {
                    if(p.alternatives.isNotEmpty()) { onKey("LITERAL:"+if(shifted) p.alternatives[p.alternativeIndex].uppercase() else p.alternatives[p.alternativeIndex]) }
                    else {
                        val x=event.getX(event.actionIndex);val y=event.getY(event.actionIndex)
                        if(isLanguageSwipe(p,x,y))activate("LANG")
                        else if(!p.languageSwipe && !finishPrediction(p,x,y,event.eventTime) && !finishSymbol(p,x,y) && p.selectedValue.isNotEmpty())activate(p.selectedValue)
                    }
                }
                if(event.actionMasked==MotionEvent.ACTION_UP) performClick()
            }
            MotionEvent.ACTION_CANCEL -> cancelTouches()
        }
        if(event.actionMasked==MotionEvent.ACTION_MOVE)postInvalidateOnAnimation() else invalidate()
        return true
    }
    private fun scheduleLongPress(id: Int,p: Press) {
        val job=object: Runnable { override fun run() {
            if(presses[id]!==p) return
            val value=p.selectedValue
            when(value) {
                "DELETE" -> { activate("DELETE");p.handled=true;handler.postDelayed(this,55) }
                "SPACE" -> { if(!searching) startTrackpad(p) }
                "LANG" -> { onKey("PICKER");p.handled=true }
                "EMOJI" -> { onKey("SETTINGS");p.handled=true }
                "@" -> if(canOpenEmojiFromAt(value)) { p.handled=true;activate("EMOJI") }
                else -> if(!policy.password && !searching) {
                    val symbols=if(preferences.options.symbolHints || preferences.options.longPressSymbols || (showToolbar && value==".")) {
                        val hints=keys.getOrNull(p.index)?.symbols.orEmpty()
                        if(preferences.options.symbolHints && symbolShift)hints.asReversed() else hints
                    } else emptyList()
                    p.alternatives=symbols+KeyboardLayout.alternativeCharacters(value)
                }
            }
            invalidate()
        } }
        p.job=job;handler.postDelayed(job,(when(keys[p.index].value) { "DELETE"->min(350,preferences.options.longPressDelay);"SPACE"->preferences.options.trackpadDelay;else->preferences.options.longPressDelay }).toLong())
    }
    private fun startTrackpad(p: Press) {
        p.job?.let(handler::removeCallbacks)
        onKey("CURSOR_START");p.cursor=true;p.handled=true;p.motion=TrackpadMotion();p.lastX=p.x;p.lastTime=android.os.SystemClock.uptimeMillis();onFeedback();announceForAccessibility("Điều khiển con trỏ")
    }
    private fun activate(value: String) {
        if(!isKeyEnabled(value))return
        when {
            value=="NEXT_CANDIDATES" -> { candidatePage=(candidatePage+1)%max(1,ceil(candidates.size/3f).toInt());rebuild() }
            value.startsWith("EMOJI:") -> { onKey(value); if(searching) { query="";updateEmoji();rebuild() } }
            value=="EMOJI" -> if(!policy.password && !policy.numeric) { onKey("FINISH");searching=false;mode=LayoutMode.EMOJI;page=0;updateEmoji();rebuild();requestLayout() }
            value=="ABC" -> { mode=LayoutMode.LETTERS;searching=false;query="";rebuild();requestLayout() }
            value=="SEARCH" -> { searching=true;mode=LayoutMode.LETTERS;page=0;updateEmoji();rebuild();requestLayout() }
            value=="CLOSE_SEARCH" -> { searching=false;query="";mode=LayoutMode.EMOJI;updateEmoji();rebuild();requestLayout() }
            value.startsWith("GROUP:") -> {
                val selected=value.removePrefix("GROUP:").toIntOrNull()
                if(selected!=null && selected in availableGroups) {group=selected;query="";page=0;updateEmoji();rebuild();announceForAccessibility(repository?.groups?.getOrNull(group).orEmpty())}
            }
            value.startsWith("CATEGORY_") -> { query="";val current=availableGroups.indexOf(group);group=availableGroups[(current+if(value.endsWith("NEXT")) 1 else availableGroups.size-1)%availableGroups.size];page=0;updateEmoji();rebuild();announceForAccessibility(repository?.groups?.getOrNull(group).orEmpty()) }
            value.startsWith("PAGE_") -> { val count=max(1,ceil(emojiResults.size/emojiCapacity.toFloat()).toInt());page=(page+if(value.endsWith("NEXT")) 1 else count-1)%count;rebuild() }
            value=="MODE" -> { mode=if(mode==LayoutMode.LETTERS) LayoutMode.NUMBERS else LayoutMode.LETTERS;rebuild();requestLayout() }
            value=="SYMBOLS" -> { mode=if(mode==LayoutMode.SYMBOLS) LayoutMode.NUMBERS else LayoutMode.SYMBOLS;rebuild() }
            searching && value=="DELETE" -> { query=query.dropLast(1);updateEmoji();rebuild() }
            searching && (value.length==1 || value=="SPACE") -> { query+=if(value=="SPACE") " " else value;updateEmoji();rebuild() }
            searching && value=="RETURN" -> { mode=LayoutMode.EMOJI;searching=false;rebuild();requestLayout() }
            else -> { onKey(value);if(value=="'" && preferences.options.apostropheReturn && mode!=LayoutMode.LETTERS) { mode=LayoutMode.LETTERS;rebuild();requestLayout() } }
        }
        invalidate();sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
    }
    private fun updateEmoji() { emojiResults=(if(searching || query.isNotBlank()) repository?.search(query) else repository?.group(group,preferences.recentEmoji))?.map { it.glyph } ?: emptyList() }
    private fun cancelTouches(clearHeader: Boolean=true) {
        if(clearHeader)headerDrag=null
        presses.values.forEach { it.job?.let(handler::removeCallbacks) }
        if(presses.values.any { it.cursor })onKey("CURSOR_END")
        presses.clear();glideStroke.clear();flight?.cancel();flight=null;flyingWord=null;invalidate()
    }
    override fun onDetachedFromWindow() { cancelTouches();super.onDetachedFromWindow() }
    override fun performClick(): Boolean { super.performClick();return true }

    // Virtual children make every canvas key independently discoverable and clickable by TalkBack.
    private val accessibility = object: AccessibilityNodeProvider() {
        override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? {
            if(virtualViewId==View.NO_ID) return AccessibilityNodeInfo.obtain(this@IosKeyboardView).apply {
                onInitializeAccessibilityNodeInfo(this);keys.indices.filter { i -> !keys[i].value.startsWith("GROUP:") || keys[i].bounds.right>boardLeft && keys[i].bounds.left<boardLeft+boardWidth }.forEach { addChild(this@IosKeyboardView,it) }
            }
            val key=keys.getOrNull(virtualViewId) ?: return null
            return AccessibilityNodeInfo.obtain().apply {
                setSource(this@IosKeyboardView,virtualViewId);setParent(this@IosKeyboardView)
                packageName=context.packageName;className="android.widget.Button";text=accessibleLabel(key)
                isEnabled=isKeyEnabled(key.value);isClickable=isEnabled;isFocusable=true;isVisibleToUser=isShown && (!key.value.startsWith("GROUP:") || key.bounds.right>boardLeft && key.bounds.left<boardLeft+boardWidth)
                isSelected=key.value=="GROUP:$group"
                setBoundsInParent(Rect(key.bounds.left.toInt(),key.bounds.top.toInt(),key.bounds.right.toInt(),key.bounds.bottom.toInt()))
                val location=IntArray(2);getLocationOnScreen(location)
                setBoundsInScreen(Rect((location[0]+key.bounds.left).toInt(),(location[1]+key.bounds.top).toInt(),(location[0]+key.bounds.right).toInt(),(location[1]+key.bounds.bottom).toInt()))
                if(isEnabled)addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
                if(canOpenEmojiFromAt(key.value))addAction(AccessibilityNodeInfo.AccessibilityAction(
                    AccessibilityNodeInfo.ACTION_LONG_CLICK,"Mở emoji"))
                flickLabels.firstOrNull { it.bounds===key.bounds }?.let {
                    addAction(AccessibilityNodeInfo.AccessibilityAction(flickAccessibilityAction,"Nhập ${flickText(it.suggestion)}"))
                }
                addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS)
                addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS)
                isAccessibilityFocused=hovered==virtualViewId
            }
        }
        override fun performAction(virtualViewId: Int,action: Int,arguments: Bundle?): Boolean {
            val key=keys.getOrNull(virtualViewId) ?: return false
            when(action) {
                AccessibilityNodeInfo.ACTION_CLICK -> { if(!isKeyEnabled(key.value))return false;activate(key.value);onFeedback();return true }
                AccessibilityNodeInfo.ACTION_LONG_CLICK -> { if(!canOpenEmojiFromAt(key.value))return false;activate("EMOJI");return true }
                flickAccessibilityAction -> {
                    val word=flickLabels.firstOrNull { it.bounds===key.bounds }?.suggestion ?: return false
                    if(!onFlickWord(word))return false
                    onFeedback()
                    return true
                }
                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> { hovered=virtualViewId;sendVirtualEvent(virtualViewId,AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED);invalidate();return true }
                AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> { hovered=-1;sendVirtualEvent(virtualViewId,AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);invalidate();return true }
            }
            return false
        }
    }
    private fun accessibleLabel(key: DrawKey): String = when(key.value) {
        "SHIFT" -> if(capsLock) "Khóa chữ hoa" else if(shifted) "Chữ hoa đang bật" else "Chữ hoa"
        "DELETE" -> "Xóa"; "EMOJI" -> "Emoji"; "SPACE" -> "Dấu cách. Giữ để di chuyển con trỏ"
        "TOOLS" -> "Công cụ: dịch, bảng nhớ tạm, giọng nói"; "TOOLS_CLOSE" -> "Đóng công cụ, hiện gợi ý"
        "RETURN" -> if(searching)"Xem kết quả emoji"else if(policy.actionLabel=="return") "Xuống dòng" else key.label
        else -> if(key.value.startsWith("GROUP:"))repository?.groups?.getOrNull(key.value.removePrefix("GROUP:").toIntOrNull() ?: -1).orEmpty()else key.label
    }
    private fun sendVirtualEvent(id: Int,type: Int) {
        val e=AccessibilityEvent.obtain(type);e.setSource(this,id);e.packageName=context.packageName;e.className="android.widget.Button"
        keys.getOrNull(id)?.let { e.text.add(accessibleLabel(it)) };parent?.requestSendAccessibilityEvent(this,e)
    }
    override fun getAccessibilityNodeProvider() = accessibility
    override fun dispatchHoverEvent(event: MotionEvent): Boolean {
        val manager=context.getSystemService(AccessibilityManager::class.java)
        if(manager.isTouchExplorationEnabled) {
            val next=if(event.actionMasked==MotionEvent.ACTION_HOVER_EXIT) -1 else hit(event.x,event.y)
            if(next!=hovered) { if(hovered>=0) sendVirtualEvent(hovered,AccessibilityEvent.TYPE_VIEW_HOVER_EXIT);hovered=next;if(next>=0) sendVirtualEvent(next,AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) }
            invalidate();return true
        }
        return super.dispatchHoverEvent(event)
    }
}
