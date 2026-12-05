package dev.luma.keyboard.translation

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.*
import android.view.View
import android.view.Gravity
import android.widget.*
import dev.luma.keyboard.R

enum class TranslationStatus { CHECKING, NEEDS_MODEL, DOWNLOADING, READY, TRANSLATING, RETRY }

// Explicit native styling inside the IME; no AppCompat theme.
@android.annotation.SuppressLint("AppCompatCustomView")
class TranslationPanel(context: Context): LinearLayout(context) {
    var onSource: (String)->Unit={}
    var onTarget: (String)->Unit={}
    var onSwap: ()->Unit={}
    var onClose: ()->Unit={}
    var onTranslate: ()->Unit={}
    var onDownload: ()->Unit={}
    var onInsert: ()->Unit={}
    var onCancel: ()->Unit={}
    var onClear: ()->Unit={}
    var onText: ()->Unit={}
    var onSelection: ()->Unit={}
    var mutating=false
    private val density=resources.displayMetrics.density
    private var dark=false
    private val ink get()=if(dark)Color.WHITE else Color.rgb(20,20,24)
    private val secondaryInk get()=if(dark)Color.LTGRAY else Color.DKGRAY
    private val selectionColor get()=if(dark)Color.rgb(130,185,255) else Color.rgb(0,102,214)
    private var popup: PopupWindow?=null
    private var source="vi"
    private var target="en"
    private var translated=""
    private var provider: OnlineTranslationProvider?=null
    private var showAttribution=false
    private var providerNotice: String?=null
    var recentSources=emptyList<String>()
    var recentTargets=emptyList<String>()
    var offlineLanguages=emptySet<String>()
    var canDownloadOffline=false
    private var status=TranslationStatus.CHECKING
    private var message=""
    private val toolbar=LinearLayout(context)
    private val back=button("‹"){onClose()}.apply {contentDescription="Đóng bảng dịch";textSize=28f}
    private val from: TextView=button("Tiếng Việt"){pick(true)}
    private val to: TextView=button("Tiếng Anh"){pick(false)}
    private val swap=button("⇄"){onSwap()}.apply {contentDescription="Đảo ngôn ngữ dịch";textSize=20f}
    private val action=button("Chèn") {
        when(status) {
            TranslationStatus.DOWNLOADING -> onCancel()
            TranslationStatus.NEEDS_MODEL -> onDownload()
            TranslationStatus.RETRY -> onTranslate()
            else -> if(translated.isNotBlank())onInsert()
        }
    }
    private val sourceBox=FrameLayout(context)
    val editor=object: EditText(context) {
        override fun onSelectionChanged(start: Int,end: Int) {super.onSelectionChanged(start,end);if(!mutating)onSelection()}
    }
    private val clearSource=button("×"){onClear()}.apply {contentDescription="Xóa văn bản cần dịch";textSize=22f;visibility=View.GONE}
    private val meta=LinearLayout(context)
    private val output=TextView(context)
    private val badge=ImageView(context)
    private val microsoftLabel=TextView(context).apply {text="Microsoft Translator";textSize=11f}
    init {
        orientation=VERTICAL;setPadding(dp(6),0,dp(6),dp(2))
        toolbar.gravity=Gravity.CENTER_VERTICAL;addView(toolbar,LayoutParams(-1,dp(40)))
        toolbar.addView(back,LayoutParams(dp(36),-1))
        toolbar.addView(from,LayoutParams(0,-1,1f));toolbar.addView(swap,LayoutParams(dp(32),-1));toolbar.addView(to,LayoutParams(0,-1,1f))
        action.textSize=12f;toolbar.addView(action,LayoutParams(dp(64),dp(36)))
        editor.hint="Nhập văn bản cần dịch";editor.contentDescription="Văn bản cần dịch";editor.textSize=16f
        editor.inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        editor.imeOptions=android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION
        editor.showSoftInputOnFocus=false;editor.filters=arrayOf(InputFilter.LengthFilter(TranslationDraft.LIMIT))
        editor.isSingleLine=false;editor.setHorizontallyScrolling(false);editor.minLines=1;editor.minimumHeight=dp(44)
        editor.gravity=Gravity.START or Gravity.CENTER_VERTICAL
        editor.setPadding(dp(12),dp(2),dp(40),dp(2))
        editor.addTextChangedListener(object: TextWatcher {
            override fun beforeTextChanged(s: CharSequence?,start: Int,count: Int,after: Int){}
            override fun onTextChanged(s: CharSequence?,start: Int,before: Int,count: Int){}
            override fun afterTextChanged(s: Editable?){
                clearSource.visibility=if(s.isNullOrEmpty())View.GONE else View.VISIBLE
                onText()
            }
        })
        sourceBox.addView(editor,FrameLayout.LayoutParams(-1,-2))
        sourceBox.addView(clearSource,FrameLayout.LayoutParams(dp(40),-1,Gravity.END));addView(sourceBox,LayoutParams(-1,-2))
        meta.gravity=Gravity.CENTER_VERTICAL;meta.setPadding(dp(8),dp(5),dp(4),dp(5))
        meta.minimumHeight=dp(28)
        addView(meta,LayoutParams(-1,-2).apply {topMargin=dp(3)})
        output.textSize=13f;output.ellipsize=TextUtils.TruncateAt.END
        output.includeFontPadding=false
        output.setOnClickListener {if(translated.isNotBlank())showFullResult()}
        meta.addView(output,LayoutParams(0,-2,1f))
        badge.scaleType=ImageView.ScaleType.FIT_CENTER;badge.contentDescription="Powered by Google Translate"
        meta.addView(badge,LayoutParams(dp(150),dp(18)))
        meta.addView(microsoftLabel,LayoutParams(-2,-2).apply {marginStart=dp(8)})
        applyOrientation();palette(false)
    }
    private fun dp(value: Int)=(value*density).toInt()
    private fun button(label: String,click: ()->Unit)=TextView(context).apply {
        text=label;textSize=13f;maxLines=2;ellipsize=TextUtils.TruncateAt.END;gravity=Gravity.CENTER
        setPadding(dp(3),0,dp(3),0);isClickable=true;isFocusable=true;contentDescription=label;setOnClickListener {click()}
    }
    fun languages(source: String,target: String) {
        this.source=source;this.target=target
        from.text=TranslationLanguages.label(source)+" ▾";to.text=TranslationLanguages.label(target)+" ▾"
        from.contentDescription="Ngôn ngữ nguồn: ${TranslationLanguages.label(source)}";to.contentDescription="Ngôn ngữ đích: ${TranslationLanguages.label(target)}"
    }
    fun status(value: TranslationStatus,message: String="") {
        if(status==value && this.message==message)return
        status=value;this.message=message;render()
    }
    fun result(text: String,provider: OnlineTranslationProvider?=null,showAttribution: Boolean=true,notice: String?=null) {
        if(translated==text && this.provider==provider && this.showAttribution==showAttribution && providerNotice==notice)return
        if(translated.isNotBlank())popup?.dismiss()
        translated=text;this.provider=provider;this.showAttribution=showAttribution;providerNotice=notice;render()
    }
    private fun render() {
        val result=translated.isNotBlank()
        val label=when(status) {
            TranslationStatus.DOWNLOADING -> "Hủy chờ" to "Hủy chờ tải gói dịch"
            TranslationStatus.NEEDS_MODEL -> "Tải gói" to "Tải gói dịch"
            TranslationStatus.RETRY -> "Thử lại" to "Thử dịch lại"
            else -> "Chèn" to "Chèn bản dịch"
        }
        action.text=label.first;action.contentDescription=label.second
        action.isEnabled=result || status in setOf(TranslationStatus.DOWNLOADING,TranslationStatus.NEEDS_MODEL,TranslationStatus.RETRY)
        action.alpha=if(action.isEnabled)1f else .4f
        action.setTextColor(if(result)Color.WHITE else if(dark)Color.rgb(130,185,255)else Color.rgb(0,102,214))
        action.background=GradientDrawable().apply {setColor(if(result)Color.rgb(0,122,255)else if(dark)Color.rgb(65,65,70)else Color.rgb(230,234,244));cornerRadius=dp(17).toFloat()}
        meta.visibility=if(result || message.isNotBlank())View.VISIBLE else View.GONE
        output.text=if(result)translated else message
        output.contentDescription=if(result)"Bản dịch: $translated. Chạm để xem đầy đủ" else message
        output.isClickable=result;output.isFocusable=result
        val microsoft=provider==OnlineTranslationProvider.MICROSOFT
        badge.visibility=if(result && showAttribution && !microsoft)View.VISIBLE else View.GONE
        microsoftLabel.visibility=if(result && showAttribution && microsoft)View.VISIBLE else View.GONE
    }
    fun clear(){popup?.dismiss();mutating=true;editor.text?.clear();mutating=false;translated="";render()}
    fun confirmDownload(download: (Boolean)->Unit) {
        val body=LinearLayout(context).apply {orientation=VERTICAL;setPadding(dp(12),dp(8),dp(12),dp(8))}
        body.addView(TextView(context).apply {text="Tải gói ~30 MB/ngôn ngữ để dịch trên máy khi ngoại tuyến. SDK Google có gửi số liệu sử dụng/hiệu năng. Hủy chờ không dừng tác vụ tải của SDK.";setTextColor(this@TranslationPanel.ink);textSize=14f},LayoutParams(-1,-2))
        val window=PopupWindow(body,dp(300),-2,false)
        listOf("Tải qua Wi-Fi" to true,"Tải qua mạng hiện tại" to false).forEach {(label,wifi)->body.addView(button(label){window.dismiss();download(wifi)}.apply {setTextColor(if(dark)Color.CYAN else Color.BLUE)},LayoutParams(-1,dp(48)))}
        showPopup(window,body,action)
    }
    private fun showFullResult() {
        val body=TextView(context).apply {text=translated;textSize=16f;setTextColor(this@TranslationPanel.ink);setPadding(dp(12),dp(10),dp(12),dp(10));setTextIsSelectable(true)}
        val scroll=ScrollView(context).apply {addView(body)}
        val expanded=LinearLayout(context).apply {orientation=VERTICAL;addView(scroll,LayoutParams(-1,0,1f))}
        if(showAttribution) {
            val label=provider?.label ?: "ML Kit · Ngoại tuyến"
            expanded.addView(TextView(context).apply {
                text=listOfNotNull(label,providerNotice).joinToString("\n")
                textSize=11f;setTextColor(secondaryInk);setPadding(dp(12),dp(4),dp(8),dp(6))
            },LayoutParams(-1,-2))
            if(provider!=OnlineTranslationProvider.MICROSOFT) {
                expanded.addView(ImageView(context).apply {
                    setImageResource(if(dark)R.drawable.google_translate_attribution_white else R.drawable.google_translate_attribution)
                    scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription="Powered by Google Translate"
                },LayoutParams(dp(150),dp(18)).apply {gravity=Gravity.END})
            }
        }
        showPopup(PopupWindow(expanded,dp(300),dp(208),false),expanded,output)
    }
    private fun popupWidth()=(if(width>0)width else resources.displayMetrics.widthPixels)-dp(12)
    private fun pick(isSource: Boolean) {
        val selected=if(isSource)source else target
        val body=LinearLayout(context).apply {orientation=VERTICAL;setPadding(0,dp(4),0,dp(4))}
        val scroll=ScrollView(context).apply {addView(body)}
        val window=PopupWindow(scroll,popupWidth(),minOf(dp(320),(resources.displayMetrics.heightPixels*.45f).toInt()),false)
        fun header(text: String)=body.addView(TextView(context).apply {this.text=text;textSize=12f;typeface=Typeface.DEFAULT_BOLD;setTextColor(secondaryInk);setPadding(dp(16),dp(10),dp(16),dp(4))},LayoutParams(-1,-2))
        fun row(code: String) {
            val line=LinearLayout(context).apply {gravity=Gravity.CENTER_VERTICAL;setPadding(dp(16),0,dp(16),0);isClickable=true;isFocusable=true
                setOnClickListener {window.dismiss();if(isSource)onSource(code)else onTarget(code)}
                contentDescription=TranslationLanguages.label(code)+(if(code==selected)", đang chọn" else "")+(if(code in offlineLanguages)", có gói ngoại tuyến" else "")}
            line.addView(TextView(context).apply {text=TranslationLanguages.label(code);textSize=16f;setTextColor(if(code==selected)selectionColor else ink);if(code==selected)typeface=Typeface.DEFAULT_BOLD},LayoutParams(0,-2,1f))
            if(code in offlineLanguages)line.addView(TextView(context).apply {text="ngoại tuyến";textSize=11f;setTextColor(secondaryInk)},LayoutParams(-2,-2).apply {marginEnd=dp(8)})
            if(code==selected)line.addView(TextView(context).apply {text="✓";textSize=16f;setTextColor(selectionColor)})
            body.addView(line,LayoutParams(-1,dp(46)))
        }

        val recent=(if(isSource)recentSources else recentTargets).filter {TranslationLanguages.known(it)}
        if(canDownloadOffline) {
            body.addView(button("Tải gói ngoại tuyến cho cặp hiện tại"){window.dismiss();onDownload()}.apply {
                setTextColor(selectionColor);textSize=14f
            },LayoutParams(-1,dp(48)))
        }
        if(recent.isNotEmpty()){header("GẦN ĐÂY");recent.forEach(::row)}
        header("TẤT CẢ NGÔN NGỮ");TranslationLanguages.all.forEach {row(it.code)}
        showPopup(window,scroll,toolbar,dp(6))
    }
    private fun showPopup(window: PopupWindow,view: View,anchor: View,offsetX: Int=0) {
        popup?.dismiss();view.background=GradientDrawable().apply {setColor(if(dark)Color.rgb(45,45,48)else Color.WHITE);cornerRadius=dp(12).toFloat()}
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));window.isOutsideTouchable=true;window.elevation=dp(8).toFloat();window.inputMethodMode=PopupWindow.INPUT_METHOD_NOT_NEEDED
        popup=window;window.showAsDropDown(anchor,offsetX,0)
    }
    fun palette(value: Boolean) {
        dark=value;setBackgroundColor(if(dark)Color.rgb(51,51,51)else Color.rgb(213,215,223))
        listOf(back,from,to,swap,output,editor,clearSource).forEach {it.setTextColor(ink)}
        microsoftLabel.setTextColor(secondaryInk)
        editor.setHintTextColor(if(dark)Color.LTGRAY else Color.DKGRAY)
        editor.background=GradientDrawable().apply {setColor(if(dark)Color.rgb(75,75,78)else Color.WHITE);cornerRadius=dp(22).toFloat()}
        meta.background=GradientDrawable().apply {setColor(if(dark)Color.rgb(62,62,66)else Color.rgb(240,242,246));cornerRadius=dp(10).toFloat()}
        badge.setImageResource(if(dark)R.drawable.google_translate_attribution_white else R.drawable.google_translate_attribution)
        render()
    }
    fun applyOrientation(){
        val landscape=resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE
        toolbar.layoutParams.height=dp(if(landscape)36 else 40)
        editor.maxLines=if(landscape)2 else 3
        output.maxLines=if(landscape)1 else 2
        requestLayout()
    }
    override fun onDetachedFromWindow(){popup?.dismiss();super.onDetachedFromWindow()}
}
