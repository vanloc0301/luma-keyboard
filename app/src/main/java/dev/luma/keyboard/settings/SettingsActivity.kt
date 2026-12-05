package dev.luma.keyboard.settings

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.luma.keyboard.engine.InputLanguage
import dev.luma.keyboard.engine.HandwritingRecognizer
import dev.luma.keyboard.engine.HandwritingLanguage
import dev.luma.keyboard.R
import dev.luma.keyboard.BuildConfig
import dev.luma.keyboard.clipboard.ClipboardHistory
import dev.luma.keyboard.ibbkey.IBBKeyFeatures
import dev.luma.keyboard.translation.OnlineTranslationProvider
import dev.luma.keyboard.translation.OnlineTranslationSettings
import dev.luma.keyboard.voice.VoiceModels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Palette(val background: Color,val surface: Color,val text: Color,val secondary: Color,val line: Color,val accent: Color=Color(0xff0066d6),val onAccent: Color=Color.White)
private val LocalPalette=staticCompositionLocalOf { Palette(Color(0xfff2f2f7),Color.White,Color(0xff151519),Color(0xff55555c),Color(0xffd1d1d6)) }
private val LumaFont=FontFamily(Font(R.font.inter_keyboard,FontWeight.Normal))
class SettingsActivity : ComponentActivity() {
    private var enabled by mutableStateOf(false)
    private var selected by mutableStateOf(false)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store=SettingsStore(this)
        val learningStore=LearningStore(this)
        val translationSettings=OnlineTranslationSettings(this)
        setContent {
            val prefs by store.preferences.collectAsState(initial=KeyboardPreferences())
            val learning by learningStore.state.collectAsState(initial=LearningState())
            val scope=rememberCoroutineScope()
            val dark=prefs.theme.isDark(LocalConfiguration.current.uiMode)
            val palette=if(dark) Palette(Color(0xff000000),Color(0xff1c1c1e),Color.White,Color(0xffb0b0b8),Color(0xff454549),Color(0xff66adff),Color(0xff001c3d)) else LocalPalette.current
            SideEffect {
                val style=if(dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT) else SystemBarStyle.light(android.graphics.Color.TRANSPARENT,android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle=style,navigationBarStyle=style)
            }
            var screen by remember { mutableIntStateOf(0) }
            val scrollStates=remember { mutableMapOf<Int,ScrollState>() }
            BackHandler(enabled=screen!=0) { screen=0 }
            CompositionLocalProvider(LocalPalette provides palette) {
                Column(Modifier.fillMaxSize().background(palette.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
                    val title=when(screen) { 1->"Gõ thử";2->"Ngôn ngữ";3->"Chủ đề";4->"Phản hồi bàn phím";5->"Quyền riêng tư";6->"Bàn phím một tay";7->"Nguồn và giấy phép";8->"Viết tay";9->"Lựa chọn ưu tiên";10->"Chỉnh sửa và đề xuất";11->"Từ điển cá nhân";12->"Bảng nhớ tạm";13->"Nhập bằng giọng nói";14->"Dịch";else->"Bàn phím" }
                    Box(Modifier.fillMaxWidth().heightIn(min=54.dp).padding(horizontal=8.dp)) {
                        Label(title,17,true,modifier=Modifier.align(Alignment.Center).padding(horizontal=64.dp,vertical=16.dp))
                        if(screen!=0) Box(Modifier.align(Alignment.CenterStart).size(48.dp).semantics { contentDescription="Quay lại Bàn phím" }.clickable(role=Role.Button) { screen=0 },contentAlignment=Alignment.Center) { Chevron(false,palette.accent) }
                        if(screen==0) Box(Modifier.align(Alignment.CenterEnd).heightIn(min=48.dp).clickable(role=Role.Button) { screen=1 }.padding(horizontal=12.dp,vertical=14.dp)) { Label("Gõ thử",17,color=palette.accent) }
                    }
                    Column(Modifier.weight(1f).verticalScroll(scrollStates.getOrPut(screen){ScrollState(0)}).padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(24.dp)) {
                        Spacer(Modifier.height(0.dp))
                        if(screen==0) {
                            if(!selected) Group("THIẾT LẬP LUMA") {
                                SettingsLink("Bật bàn phím",if(enabled) "Đã bật" else "") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
                                Separator()
                                SettingsLink("Chọn bàn phím","") { getSystemService(InputMethodManager::class.java).showInputMethodPicker() }
                            }
                            Group("") {
                                SettingsLink("Bàn phím",prefs.enabledLanguages.map { it.tag }.distinct().size.toString()) { screen=2 }
                                Separator()
                                SettingsLink("Lựa chọn ưu tiên","") { screen=9 }
                                Separator()
                                SettingsLink("Chỉnh sửa và đề xuất","") { screen=10 }
                                Separator()
                                SettingsLink("Từ điển cá nhân","") { screen=11 }
                                Separator()
                                SettingsLink("Bảng nhớ tạm",if(prefs.options.clipboardEnabled)"Bật"else"Tắt") { screen=12 }
                                Separator()
                                SettingsLink("Nhập bằng giọng nói",if(prefs.options.voiceEnabled)"Bật"else"Tắt") { screen=13 }
                                Separator()
                                SettingsLink("Dịch",if(translationSettings.enabled)"Trực tuyến"else"Trên máy") { screen=14 }
                                Separator()
                                SettingsLink("Chủ đề",prefs.theme.label.substringBefore(" ·")) { screen=3 }
                                Separator()
                                SettingsLink("Bàn phím một tay",when(prefs.oneHand) { OneHand.OFF->"Tắt";OneHand.LEFT->"Trái";OneHand.RIGHT->"Phải" }) { screen=6 }
                                if(prefs.language==InputLanguage.CHINESE_PINYIN) {
                                    Separator()
                                    SettingsLink("Viết tay tiếng Trung",prefs.handwritingTag) { screen=8 }
                                }
                            }
                            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                Group("TẤT CẢ BÀN PHÍM") {
                                    Toggle("Tự động viết hoa đầu câu",prefs.autoCap) { scope.launch { store.save(prefs.copy(autoCap=it)) } }
                                    Separator()
                                    Toggle("Xem trước ký tự",prefs.preview) { scope.launch { store.save(prefs.copy(preview=it)) } }
                                    Separator()
                                    Toggle("Phím tắt “.”",prefs.doubleSpace) { scope.launch { store.save(prefs.copy(doubleSpace=it)) } }
                                }
                                Footnote("Chạm hai lần vào dấu cách để chèn dấu chấm, theo sau là một dấu cách.")
                            }
                            Group("") {
                                SettingsLink("Phản hồi bàn phím","") { screen=4 }
                                Separator()
                                SettingsLink("Quyền riêng tư","") { screen=5 }
                            }
                            Footnote("Giữ dấu cách để di chuyển con trỏ. Chạm Shift hai lần để khóa chữ hoa.\n\niBBKey ${BuildConfig.VERSION_NAME} · ${if(BuildConfig.DEBUG) "Bản phát triển" else "Bản release"}")
                        } else if(screen==2) {
                            Group("ĐANG SỬ DỤNG") {
                                Choices(prefs.enabledLanguages,prefs.language,{ it.label }) { scope.launch { store.setLanguage(it) } }
                            }
                            Group("CÓ SẴN TRONG ỨNG DỤNG") {
                                InputLanguage.entries.forEachIndexed { index,language ->
                                    if(index>0) Separator()
                                    Toggle(language.label,language in prefs.enabledLanguages) { enabled -> scope.launch { store.setEnabled(language,enabled) } }
                                }
                            }
                            Footnote("Bật các bàn phím bạn muốn dùng. Chạm địa cầu để chuyển giữa các bàn phím đã bật. Tiếng Nhật Romaji→Kana; chuyển Kana→Kanji cần bộ máy riêng.")
                        } else if(screen==3) {
                            Group("CHỦ ĐỀ BÀN PHÍM") {
                                Choices(KeyboardTheme.entries,prefs.theme,KeyboardTheme::label) { scope.launch { store.save(prefs.copy(theme=it)) } }
                            }
                            Group("") { Toggle("Kiểu iOS 26",prefs.options.ios26Style) { scope.launch { store.save(prefs.copy(options=prefs.options.copy(ios26Style=it))) } } }
                            Footnote("Khung bo góc, phím bo tròn không bóng, phím cách trống, Return dạng ↵ và nền mờ (Android 12+ nếu máy hỗ trợ làm mờ).")
                            Group("KÍCH THƯỚC") {
                                Stepper("Chiều cao khi dựng dọc",prefs.rowHeight,42,76,2,"${prefs.rowHeight*100/54}%") { scope.launch { store.save(prefs.copy(rowHeight=it)) } }
                                Separator()
                                Stepper("Chiều cao khi xoay ngang",prefs.landscapeRowHeight,28,48,2,"${prefs.landscapeRowHeight*100/36}%") { scope.launch { store.save(prefs.copy(landscapeRowHeight=it)) } }
                                Separator()
                                Stepper("Độ rộng mặt phím",prefs.keyScale,70,115,5,"${prefs.keyScale}%") { scope.launch { store.save(prefs.copy(keyScale=it)) } }
                                Separator()
                                Stepper("Khoảng cách giữa các hàng",prefs.verticalGap,2,12,1,"${prefs.verticalGap}") { scope.launch { store.save(prefs.copy(verticalGap=it)) } }
                            }
                            KeyboardSizePreview(prefs)
                            Footnote("Chiều cao dọc và ngang được lưu riêng. Mặt phím lớn làm khe hở nhỏ hơn; vùng chạm vẫn liền nhau. Nếu màn hình không đủ chỗ, Luma tự thu chiều cao để giữ các nút ở đáy.")
                            Group("") {SettingsLink("Khôi phục kích thước mặc định","") {scope.launch {store.save(prefs.copy(rowHeight=54,landscapeRowHeight=36,keyScale=100,verticalGap=6,options=prefs.options.copy(systemFontSize=true,fontSize=100)))}}}
                            FontOptions(prefs.options) { scope.launch { store.save(prefs.copy(options=it)) } }
                            Footnote("Tự động thay đổi giao diện sáng hoặc tối theo cài đặt của điện thoại.")
                        } else if(screen==9) {
                            KeyOptions(prefs.options) { scope.launch { store.save(prefs.copy(options=it)) } }
                        } else if(screen==10) {
                            val o=prefs.options
                            var confirmClear by remember {mutableStateOf(false)}
                            Group("CÁ NHÂN HÓA TRÊN MÁY") {
                                Toggle("Học từ tôi thường gõ",learning.enabled) {scope.launch {learningStore.setEnabled(it)}}
                                if(learning.enabled) {
                                    Separator()
                                    Toggle("Nhớ địa chỉ email đã gõ",learning.emailEnabled) {scope.launch {learningStore.setEmailEnabled(it)}}
                                }
                                Separator()
                                SettingsLink(if(confirmClear)"Chạm lần nữa để xóa từ đã học" else "Xóa từ đã học",if(confirmClear)"Xóa" else "${learning.memory.words.size} từ") {
                                    if(confirmClear)scope.launch {learningStore.clear();confirmClear=false} else confirmClear=true
                                }
                            }
                            Footnote("iBBKey học tần suất từ và ngữ cảnh ngắn trên máy. Khi bật Nhớ địa chỉ email, địa chỉ hoàn chỉnh được tự gõ lặp lại sẽ được ưu tiên. Tắt công tắc email để xóa các địa chỉ đã nhớ. Mật khẩu, ô riêng tư, thanh địa chỉ web và nội dung dán được bỏ qua.")
                            Group("TỰ ĐỘNG SỬA LỖI") {
                                Toggle("Tự động sửa",o.autoCorrection) { scope.launch { store.save(prefs.copy(options=o.copy(autoCorrection=it))) } };Separator()
                                Toggle("Tự động viết hoa đầu câu",prefs.autoCap) { scope.launch { store.save(prefs.copy(autoCap=it)) } }
                            }
                            Group("CHÍNH TẢ VÀ NGỮ PHÁP") {
                                SettingsLink("Trình kiểm tra chính tả mặc định","") { runCatching { startActivity(Intent("android.settings.SPELL_CHECKER_SETTINGS")) }.onFailure { android.widget.Toast.makeText(this@SettingsActivity,"Mở Cài đặt hệ thống → Ngôn ngữ → Kiểm tra chính tả để chọn Luma",android.widget.Toast.LENGTH_LONG).show() } };Separator()
                                Toggle("Kiểm tra lỗi chính tả",o.checkSpelling) { scope.launch { store.save(prefs.copy(options=o.copy(checkSpelling=it))) } };Separator()
                                if(android.os.Build.VERSION.SDK_INT>=31)Toggle("Kiểm tra ngữ pháp cơ bản",o.checkGrammar) { scope.launch { store.save(prefs.copy(options=o.copy(checkGrammar=it))) } }
                            }
                            Footnote("Chọn Luma làm trình kiểm tra mặc định để kiểm tra trong các ứng dụng có hỗ trợ. Chính tả dùng từ điển Việt/Anh; ngữ pháp hiện có quy tắc lặp từ và một số mẫu câu tiếng Anh. Chỉ xử lý trên máy. Nhấn Xóa ngay sau tự sửa để hoàn tác.")
                            Group("ĐỀ XUẤT") {
                                Toggle("Vuốt lên để nhập từ",o.flickWords) { scope.launch { store.save(prefs.copy(options=o.copy(flickWords=it))) } };Separator()
                                Toggle("Ẩn từ phản cảm phổ biến",o.blockOffensive) { scope.launch { store.save(prefs.copy(options=o.copy(blockOffensive=it))) } }
                            }
                            Footnote("Với tiếng Việt và tiếng Anh, vuốt lên từ phím có nhãn để nhập từ hoặc cụm từ do iBBKey dự đoán.")
                        } else if(screen==11) {
                            DictionarySettings(prefs.language.glideTag ?: prefs.language.tag.substringBefore('-'))
                        } else if(screen==12) {
                            ClipboardSettings(prefs.options) { scope.launch { store.save(prefs.copy(options=it)) } }
                        } else if(screen==13) {
                            VoiceSettings(prefs) { scope.launch { store.save(prefs.copy(options=it)) } }
                        } else if(screen==14) {
                            TranslationPreferences(translationSettings,prefs.options.translationToolbar) {
                                scope.launch {store.save(prefs.copy(options=prefs.options.copy(translationToolbar=it)))}
                            }
                        } else if(screen==6) {
                            Group("") {
                                Choices(OneHand.entries,prefs.oneHand,{ when(it) { OneHand.OFF->"Tắt";OneHand.LEFT->"Trái";OneHand.RIGHT->"Phải" } }) { scope.launch { store.save(prefs.copy(oneHand=it)) } }
                            }
                            Footnote("Thu gọn bàn phím về bên trái hoặc bên phải để gõ bằng một tay.")
                        } else if(screen==4) {
                            Group("") {
                                Toggle("Âm thanh",prefs.sound) { scope.launch { store.save(prefs.copy(sound=it)) } }
                                Separator()
                                Toggle("Rung khi gõ",prefs.haptics) { scope.launch { store.save(prefs.copy(haptics=it)) } }
                            }
                            if(prefs.haptics) Group("") { Stepper("Cường độ rung",prefs.hapticStrength,5,100,5,"${prefs.hapticStrength}%") { scope.launch { store.save(prefs.copy(hapticStrength=it)) } } }
                            if(prefs.sound) Group("") { Stepper("Âm lượng",prefs.options.soundVolume,0,100,5,"${prefs.options.soundVolume}%") { scope.launch { store.save(prefs.copy(options=prefs.options.copy(soundVolume=it))) } } }
                            Footnote("Cường độ rung phụ thuộc phần cứng và cài đặt rung của điện thoại.")
                        } else if(screen==5) {
                            Footnote("Học từ đã gõ mặc định bật. iBBKey lưu thống kê từ và ngữ cảnh ngắn trên máy. Tính năng nhớ email có công tắc riêng trong Chỉnh sửa và đề xuất. Khi bật, iBBKey lưu cục bộ các địa chỉ hoàn chỉnh bạn tự gõ. Việc học bỏ qua ô nhạy cảm, thanh địa chỉ web, bảng Dịch, nội dung dán và giọng nói.")
                            Footnote("Dịch mặc định chạy trên thiết bị bằng Google Translate qua ML Kit. Gói dịch khoảng 30 MB mỗi ngôn ngữ, tải khi bạn chọn. SDK có thể tải cập nhật và gửi số liệu sử dụng, hiệu năng cho Google. Khi bạn bật Dịch trực tuyến và lưu API key, nội dung đang nhập trong bảng Dịch được gửi qua HTTPS đến nhà cung cấp bạn chọn. iBBKey không lưu lịch sử dịch và chỉ ghi bản dịch vào ô nhập khi bạn bấm Chèn.\n\nDịch tự động do Google Translate cung cấp; Google không bảo đảm độ chính xác, độ tin cậy, tính thương mại, sự phù hợp cho mục đích cụ thể hoặc việc không xâm phạm quyền. Hãy kiểm tra bản dịch trước khi chèn.\n\ncloud.google.com/translate · developers.google.com/ml-kit/terms")
                            Footnote("Từ/cụm từ bạn tự thêm được lưu trong Từ điển cá nhân. Lịch sử bảng nhớ tạm mặc định tắt; khi bật, văn bản và ảnh sao chép mới được lưu cục bộ trong1giờ hoặc đến khi bạn xóa mục ghim. Quyền ảnh chỉ dùng cho tùy chọn lưu ảnh chụp màn hình mới. Không gửi clipboard lên mạng.")
                            Footnote("Bộ gõ, Pinyin, Kana và vuốt được xử lý trên thiết bị. Luma không ghi nhật ký nội dung gõ, không lưu nét viết và không học từ trường mật khẩu. Tùy chọn và emoji gần đây được lưu cục bộ.\n\nGiọng nói tiếng Việt dùng VietASR/Sherpa-ONNX; các ngôn ngữ khác dùng Vosk trên máy. Micro chỉ mở sau khi bạn cấp quyền và nhấn Bắt đầu nghe; ẩn bàn phím, đổi ô nhập hoặc nhấn Hủy sẽ dừng. Không lưu audio, không gửi âm thanh hoặc bản chép lời lên mạng. Mô hình Việt có sẵn; mô hình ngôn ngữ khác chỉ tải từ alphacephei.com khi bạn chọn Tải. Máy chủ tải mô hình có thể thấy địa chỉ IP và thông tin kết nối.\n\nViết tay dùng Google ML Kit Digital Ink. Mô hình (~20 MB/ngôn ngữ) được tải khi bạn chọn Tải mô hình; sau đó nhận dạng ngoại tuyến. SDK liên hệ Google để tải/cập nhật mô hình và gửi số liệu hiệu năng, sử dụng cùng thông tin thiết bị theo điều khoản ML Kit. Nội dung nét viết và kết quả nhận dạng được xử lý trên máy.\n\nĐiều khoản: developers.google.com/ml-kit/terms")
                            Group("") {
                                SettingsLink("Xóa emoji gần đây","") { scope.launch { store.clearRecent();android.widget.Toast.makeText(this@SettingsActivity,"Đã xóa emoji gần đây",android.widget.Toast.LENGTH_SHORT).show() } }
                                Separator()
                                SettingsLink("Nguồn và giấy phép", "") { screen=7 }
                            }
                        } else if(screen==7) {
                            val license=remember { listOf("Inter · SIL OFL" to "INTER-OFL.txt","AOSP Pinyin · Apache 2.0" to "AOSP-PINYIN-NOTICE.txt","wordfreq · Ghi công dữ liệu" to "WORDFREQ-NOTICE.md","Dữ liệu vuốt · CC BY-SA 4.0" to "CC-BY-SA-4.0.txt","Giọng nói · Nguồn" to "VOICE-NOTICE.txt","Vosk · Apache 2.0" to "VOSK-APACHE-2.0.txt","Sherpa/VietASR · Apache 2.0" to "SHERPA-APACHE-2.0.txt","Silero VAD · MIT" to "SILERO-MIT.txt","Sherpa · Thư viện phụ thuộc" to "SHERPA-DEPENDENCIES.txt","ONNX Runtime · MIT" to "ONNXRUNTIME-LICENSE.txt","ONNX Runtime · Notice" to "ONNXRUNTIME-NOTICE.txt","JNA · Notice" to "JNA-NOTICE.txt","JNA · Apache 2.0" to "JNA-AL2.0.txt").joinToString("\n\n") { (name,path) -> name+"\n"+assets.open("licenses/$path").bufferedReader().use { it.readText() } } }
                            Footnote(license)
                        } else if(screen==8) {
                            HandwritingSettings(prefs) { next -> scope.launch { store.save(next) } }
                        } else if(screen==1) {
                            Label("Ví dụ Telex: tieengs Vieetj → tiếng Việt. VNI: tie6ng1 Vie6t5. Văn bản thử chỉ nằm trong màn hình này.",15,color=palette.secondary)
                            TrialField("Văn bản",InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,EditorInfo.IME_FLAG_NO_ENTER_ACTION,112)
                            TrialField("Email",InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
                            TrialField("Địa chỉ web",InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
                            TrialField("Tìm kiếm",InputType.TYPE_CLASS_TEXT,EditorInfo.IME_ACTION_SEARCH)
                            TrialField("Số thập phân",InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,EditorInfo.IME_ACTION_DONE)
                            TrialField("Mật khẩu thử",InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,EditorInfo.IME_ACTION_DONE)
                            Label("Không nhập mật khẩu thật vào ô thử. Đóng màn hình sẽ xóa nội dung; ứng dụng không lưu lại.",13,color=palette.secondary)
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        }
    }
    override fun onResume() {
        super.onResume()
        val manager=getSystemService(InputMethodManager::class.java)
        enabled=manager.enabledInputMethodList.any { it.packageName==packageName }
        selected=Settings.Secure.getString(contentResolver,Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/")==true
    }
}

@Composable private fun KeyboardSizePreview(prefs: KeyboardPreferences) {
    var horizontal by remember {mutableStateOf(false)}
    val p=LocalPalette.current
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Group("XEM TRƯỚC") {Choices(listOf(false,true),horizontal,{if(it)"Xoay ngang" else "Dựng dọc"}) {horizontal=it}}
        key(horizontal) {
            AndroidView(factory={context ->
                val config=android.content.res.Configuration(context.resources.configuration)
                config.orientation=if(horizontal)android.content.res.Configuration.ORIENTATION_LANDSCAPE else android.content.res.Configuration.ORIENTATION_PORTRAIT
                dev.luma.keyboard.ui.IosKeyboardView(context.createConfigurationContext(config)).apply {
                    importantForAccessibility=android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    setOnTouchListener {_,_->true}
                }
            },update={it.updateState(IBBKeyFeatures.keyboardPreferences(prefs),dev.luma.keyboard.engine.EditorPolicy(1),false,false)},modifier=Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.surface))
        }
        Footnote("Thay đổi được áp dụng ngay. Dùng Gõ thử ở màn hình chính để thử cảm giác chạm.")
    }
}

@Composable private fun VoiceSettings(prefs: KeyboardPreferences,change: (TypingOptions)->Unit) {
    val context=androidx.compose.ui.platform.LocalContext.current
    val models=remember { VoiceModels(context.applicationContext) }
    val scope=rememberCoroutineScope()
    var selected by remember { mutableStateOf(VoiceModels.forLanguage(prefs.language) ?: VoiceModels.catalog.first()) }
    var busy by remember { mutableStateOf(false) };var ready by remember(selected) { mutableStateOf(models.installed(selected)!=null) }
    var message by remember(selected) { mutableStateOf("") };var token by remember { mutableLongStateOf(0) }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var microphone by remember { mutableStateOf(androidx.core.content.ContextCompat.checkSelfPermission(context,android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){microphone=it}
    Group("") { Toggle("Sử dụng nhập bằng giọng nói",prefs.options.voiceEnabled){change(prefs.options.copy(voiceEnabled=it))} }
    Group("MICRO") { SettingsLink(if(microphone)"Đã cho phép micro"else"Cho phép micro","") { if(!microphone)permission.launch(android.Manifest.permission.RECORD_AUDIO) } }
    Footnote("Chạm micro trên bàn phím rồi Bắt đầu nghe. Chỉ thu âm sau thao tác của bạn; xử lý trên thiết bị, không lưu audio và không gửi âm thanh lên máy chủ. Đổi ô nhập, ẩn bàn phím hoặc nhấn Hủy sẽ dừng micro.")
    Group("MÔ HÌNH · ${selected.language}") {
        SettingsLink(if(ready)"Đã sẵn sàng"else if(busy)"Đang chuẩn bị…"else if(selected.bundled)"Chuẩn bị mô hình có sẵn"else"Tải mô hình (${selected.megabytes} MB)","") {
            if(!ready && !busy) {
                val chosen=selected;val request=++token;busy=true
                job=scope.launch {
                    try {
                        models.prepare(chosen){percent -> scope.launch { if(token==request)message="Đang chuẩn bị · $percent%" } }
                        if(token==request){ready=true;message="Sẵn sàng để dùng ngoại tuyến"}
                    } catch(e: kotlinx.coroutines.CancellationException){if(token==request)message="Đã hủy";throw e}
                    catch(e: Exception){if(token==request)message="Chưa chuẩn bị được. Kiểm tra mạng và dung lượng rồi thử lại."}
                    finally{if(token==request)busy=false}
                }
            }
        }
        if(busy){Separator();SettingsLink("Hủy chuẩn bị",""){job?.cancel()}}
    }
    if(message.isNotBlank())Footnote(message)
    Footnote("Tiếng Việt kèm trong app, lần đầu cần giải nén khoảng78MB. Mô hình khác tải từ nhà phát hành Vosk khi bạn chọn Tải; không gửi nội dung nói. Nhập giọng nói sử dụng ngôn ngữ đang chọn trên bàn phím; bạn có thể tải trước tại đây. Một số ngôn ngữ chưa có mô hình nhỏ phù hợp.")
    Group("NGÔN NGỮ GIỌNG NÓI") { Choices(VoiceModels.catalog,selected,{ java.util.Locale.forLanguageTag(it.language).getDisplayLanguage(java.util.Locale.forLanguageTag("vi")).replaceFirstChar { c -> c.titlecase() } }) { if(!busy){selected=it;token++} } }
}

@Composable private fun ClipboardSettings(o: TypingOptions,change: (TypingOptions)->Unit) {
    val context=androidx.compose.ui.platform.LocalContext.current
    val history=remember { ClipboardHistory(context.applicationContext) }
    val clips by history.entries.collectAsState(initial=emptyList())
    val scope=rememberCoroutineScope()
    val imagePermissions=remember { if(android.os.Build.VERSION.SDK_INT>=34)arrayOf(android.Manifest.permission.READ_MEDIA_IMAGES,android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)else if(android.os.Build.VERSION.SDK_INT>=33)arrayOf(android.Manifest.permission.READ_MEDIA_IMAGES)else arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        val granted=results.values.any { it }
        change(o.copy(clipboardScreenshots=granted))
        if(!granted)android.widget.Toast.makeText(context,"Chưa được cấp quyền truy cập ảnh",android.widget.Toast.LENGTH_SHORT).show()
    }
    Group("") { Toggle("Lưu lịch sử bảng nhớ tạm",o.clipboardEnabled){change(o.copy(clipboardEnabled=it))} }
    Footnote("Chỉ lưu nội dung mới sao chép khi đang dùng Luma, sau khi bạn bật lịch sử. Không lấy mục đã có sẵn; bỏ qua nội dung được đánh dấu nhạy cảm, trường mật khẩu và chế độ ẩn danh. Mục thường hết hạn sau1giờ; mục ghim giữ đến khi bạn xóa.")
    if(o.clipboardEnabled)Group("ĐỀ XUẤT") {
        Toggle("Lưu ảnh chụp màn hình gần đây",o.clipboardScreenshots){ enabled ->
            if(!enabled)change(o.copy(clipboardScreenshots=false))else {
                if(imagePermissions.any { androidx.core.content.ContextCompat.checkSelfPermission(context,it)==android.content.pm.PackageManager.PERMISSION_GRANTED })change(o.copy(clipboardScreenshots=true))else permission.launch(imagePermissions)
            }
        }
    }
    Footnote("Chạm biểu tượng bảng nhớ tạm ở đáy bàn phím để dán. Ảnh được lưu cục bộ và chỉ dán vào ứng dụng có hỗ trợ nhận ảnh. Lưu screenshot cần quyền ảnh và Luma đang hiện; không quét ảnh chụp trước khi bật. Nếu chỉ cấp quyền một số ảnh, Luma chỉ đọc được ảnh bạn chọn. Cho phép tất cả ảnh để tự nhận screenshot mới.")
    if(o.clipboardEnabled && android.os.Build.VERSION.SDK_INT>=34)Group("") { SettingsLink("Thay đổi quyền ảnh / chọn lại ảnh",""){permission.launch(imagePermissions)} }
    Group("DỮ LIỆU ĐÃ LƯU · ${clips.size}") { SettingsLink("Xóa toàn bộ lịch sử",""){scope.launch { history.clear() }} }
    clips.forEach { entry -> Group(if(entry.pinned)"ĐÃ GHIM"else"") {
        Label(entry.label,16,modifier=Modifier.padding(16.dp));Separator()
        SettingsLink(if(entry.pinned)"Bỏ ghim"else"Ghim","") { scope.launch { if(!history.pin(entry.id))android.widget.Toast.makeText(context,"Tối đa20mục ghim",android.widget.Toast.LENGTH_SHORT).show() } };Separator()
        SettingsLink("Xóa","") { scope.launch { history.delete(entry.id) } }
    } }
}

@Composable private fun EntryField(label: String,value: String,change: (String)->Unit) {
    val p=LocalPalette.current
    Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Label(label,14,color=p.secondary)
        BasicTextField(value,change,Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.surface).padding(16.dp).semantics { contentDescription=label },textStyle=TextStyle(color=p.text,fontFamily=LumaFont,fontSize=17.sp),keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(autoCorrectEnabled=false),minLines=1)
    }
}
@Composable private fun DictionarySettings(initialLanguage: String) {
    val context=androidx.compose.ui.platform.LocalContext.current
    val dictionary=remember { PersonalDictionary(context.applicationContext) }
    val entries by dictionary.entries.collectAsState(initial=emptyList())
    val scope=rememberCoroutineScope()
    var id by remember { mutableStateOf<String?>(null) };var word by remember { mutableStateOf("") };var shortcut by remember { mutableStateOf("") }
    var language by remember { mutableStateOf(initialLanguage) }
    EntryField("Từ hoặc cụm từ",word){word=it.take(300)}
    EntryField("Phím tắt (không bắt buộc)",shortcut){shortcut=it.take(40)}
    Group("ÁP DỤNG CHO") { Choices(listOf(initialLanguage,language,"*").distinct(),language,{if(it=="*")"Tất cả ngôn ngữ"else"Ngôn ngữ · $it"}){language=it} }
    Group("") {
        SettingsLink(if(id==null)"Thêm vào từ điển"else"Lưu thay đổi","") {
            if(word.isNotBlank())scope.launch { dictionary.put(word,shortcut,language,id ?: java.util.UUID.randomUUID().toString());word="";shortcut="";id=null;android.widget.Toast.makeText(context,"Đã lưu",android.widget.Toast.LENGTH_SHORT).show() }
        }
        if(id!=null) { Separator();SettingsLink("Xóa mục này","") { scope.launch { dictionary.delete(id!!);id=null;word="";shortcut="" } } }
    }
    Footnote("Ví dụ: nhập cụm từ “Trên đường về” và phím tắt “tdv”. Gõ phím tắt rồi dấu cách để thay thế. Không áp dụng trong mật khẩu, email hoặc địa chỉ web. Từ bạn thêm chỉ lưu trên máy.")
    Group("ĐÃ LƯU · ${entries.size}") {
        entries.sortedBy { it.word }.forEachIndexed { index,entry ->
            if(index>0)Separator()
            SettingsLink(entry.word,entry.shortcut.ifBlank { entry.language }) { id=entry.id;word=entry.word;shortcut=entry.shortcut;language=entry.language }
        }
        if(entries.isEmpty())Label("Chưa có từ hoặc phím tắt",16,modifier=Modifier.padding(16.dp))
    }
}

@Composable private fun KeyOptions(o: TypingOptions,change: (TypingOptions)->Unit) {
    Group("PHÍM") {
        Toggle("Hàng số",o.numberRow){change(o.copy(numberRow=it))};Separator()
        Toggle("Hàng số cho mật khẩu",o.passwordNumberRow){change(o.copy(passwordNumberRow=it))};Separator()
        Toggle("Phím biểu tượng cảm xúc",o.emojiKey){change(o.copy(emojiKey=it))};Separator()
        Toggle("Dùng @ thay phím biểu tượng cảm xúc",o.atKeyInsteadOfEmoji){change(o.copy(atKeyInsteadOfEmoji=it))};Separator()
        Toggle("Phím chuyển đổi ngôn ngữ",o.languageKey){change(o.copy(languageKey=it))};Separator()
        Toggle("Phím dấu phẩy",o.commaKey){change(o.copy(commaKey=it))};Separator()
        Toggle("Phím dấu chấm",o.periodKey){change(o.copy(periodKey=it))}
    }
    Group("BỐ CỤC") {
        Toggle("Thanh công cụ phía trên",o.topToolbar){change(o.copy(topToolbar=it))};Separator()
        Toggle("Vuốt xuống để đóng bàn phím",o.swipeToDismiss){change(o.copy(swipeToDismiss=it))};Separator()
        Toggle("Cho phép khóa chữ hoa",o.capsLock){change(o.copy(capsLock=it))};Separator()
        Toggle("Chạm phím thông minh",o.smartTouch){change(o.copy(smartTouch=it))}
    }
    Footnote("Chạm phím thông minh cân nhắc vị trí chạm và chữ đang gõ khi chạm sát ranh giới. Không áp dụng cho mật khẩu, email hoặc địa chỉ web.")
    Footnote("Ô nhập email tự dùng phím @. Nếu đã chọn thay Emoji bằng @ khi gõ thường, giữ @ để mở Emoji. Khi bật thanh công cụ phía trên, vuốt ngang phím cách để đổi ngôn ngữ nếu đã bật phím chuyển đổi ngôn ngữ.")
    Footnote("Bắt đầu vuốt xuống từ thanh công cụ, hàng chọn chữ hoặc mép trên bàn phím để đóng.")
    Group("PHÍM TẮT") {
        Toggle("Dấu cách sau dấu câu",o.autoSpacePunctuation){change(o.copy(autoSpacePunctuation=it))};Separator()
        Toggle("Về chữ cái sau dấu nháy đơn",o.apostropheReturn){change(o.copy(apostropheReturn=it))};Separator()
        Toggle("Hiện ký hiệu trên phím",o.symbolHints){change(o.copy(symbolHints=it))}
        if(!o.symbolHints) {
            Separator()
            Toggle("Giữ phím để nhập ký hiệu",o.longPressSymbols){change(o.copy(longPressSymbols=it))};Separator()
            Toggle("Vuốt xuống để nhập ký hiệu",o.flickSymbols){change(o.copy(flickSymbols=it))}
        }
    }
    if(o.symbolHints)Footnote("Giữ phím hoặc vuốt xuống để nhập ký hiệu trên phím. Nhấn Shift để xem lớp ký hiệu thứ hai.")
    if(o.flickSymbols || o.symbolHints)Group("") { Stepper("Độ nhạy vuốt",o.flickThreshold,12,48,6,if(o.flickThreshold<=18)"Cao"else if(o.flickThreshold<=30)"Bình thường"else"Thấp") { change(o.copy(flickThreshold=it)) } }
    Group("THAO TÁC") {
        Stepper("Thời gian chạm và giữ",o.longPressDelay,200,800,20,"${o.longPressDelay} mili giây"){change(o.copy(longPressDelay=it))};Separator()
        Stepper("Giữ phím cách để di con trỏ",o.trackpadDelay,150,800,50,"${o.trackpadDelay} mili giây"){change(o.copy(trackpadDelay=it))};Separator()
        Toggle("Gõ không gạch chân",o.directTyping){change(o.copy(directTyping=it))}
    }
    Footnote("Gõ không gạch chân ghi chữ thẳng vào ô và sửa dấu tại chỗ như Laban Key. Nếu ô nhập không cho sửa an toàn, Luma tự quay lại cách gõ có gạch chân. Tiếng Trung/Nhật và bản dịch luôn dùng gạch chân.")
}

@Composable private fun FontOptions(o: TypingOptions,change: (TypingOptions)->Unit) {
    Group("PHÔNG CHỮ") { Choices(listOf("Inter","Hệ thống","Serif","Monospace"),o.font,{it}) {change(o.copy(font=it))} }
    Group("CỠ CHỮ") {
        Toggle("Dùng cỡ chữ của điện thoại",o.systemFontSize){change(o.copy(systemFontSize=it))}
        if(!o.systemFontSize) { Separator();Stepper("Cỡ chữ bàn phím",o.fontSize,80,140,5,"${o.fontSize}%"){change(o.copy(fontSize=it))} }
    }
    Group("BIỂU TƯỢNG CẢM XÚC") {
        Stepper("Kích thước emoji",o.emojiSize,80,150,10,"${o.emojiSize}%"){change(o.copy(emojiSize=it))}
    }
    Footnote("Emoji lớn hơn sẽ có ít biểu tượng trên mỗi hàng. Cỡ emoji của thiết bị có thể khác hình trên iPhone.")
}

@Composable private fun HandwritingSettings(prefs: KeyboardPreferences,save: (KeyboardPreferences)->Unit) {
    val context=androidx.compose.ui.platform.LocalContext.current
    val recognizer=remember { HandwritingRecognizer(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { recognizer.close() } }
    var status by remember { mutableStateOf("Đang kiểm tra mô hình…") }
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val selected=prefs.handwritingTag
    val activeTag by rememberUpdatedState(selected)
    LaunchedEffect(selected) {
        ready=false;busy=false;status="Đang kiểm tra mô hình $selected…"
        recognizer.downloaded(selected,{ downloaded -> if(activeTag==selected) { ready=downloaded;status=if(downloaded)"Đã tải · Dùng được ngoại tuyến"else"Chưa tải mô hình $selected" } },{ if(activeTag==selected)status=it })
    }
    Group("MÔ HÌNH ĐANG CHỌN · $selected") {
        SettingsLink(if(ready)"Mô hình sẵn sàng"else if(busy)"Đang tải mô hình…"else"Tải mô hình (~20 MB)","") {
            if(!ready && !busy) {
                busy=true;status="Đang tải $selected…"
                recognizer.download(selected,{ if(activeTag==selected) { busy=false;ready=true;status="Đã tải · Dùng được ngoại tuyến" } },{ if(activeTag==selected) { busy=false;status=it } })
            }
        }
    }
    Footnote(status)
    Footnote("Nút viết tay chữ Hán chỉ xuất hiện khi đang dùng bàn phím tiếng Trung. Mô hình tải một lần rồi nhận dạng trên máy. SDK Google gửi số liệu hiệu năng/sử dụng; xem Quyền riêng tư.")
    val languages=remember {
        listOf(HandwritingLanguage("zh-Hans","Tiếng Trung · Giản thể"),HandwritingLanguage("zh-Hant","Tiếng Trung · Phồn thể"))
    }
    Group("CHỮ HÁN") {
        Choices(languages,languages.firstOrNull { it.tag==selected } ?: languages.first(),{ it.label },{ save(prefs.copy(handwritingTag=it.tag)) })
    }
}

@Composable private fun Label(text: String,size: Int=16,bold: Boolean=false,color: Color=LocalPalette.current.text,modifier: Modifier=Modifier) {
    BasicText(text,modifier,style=TextStyle(color=color,fontSize=size.sp,lineHeight=(size*1.3).sp,fontFamily=LumaFont,fontWeight=if(bold) FontWeight.SemiBold else FontWeight.Normal))
}

@Composable private fun TranslationPreferences(settings: OnlineTranslationSettings,toolbar: Boolean,setToolbar: (Boolean)->Unit) {
    val scope=rememberCoroutineScope()
    val palette=LocalPalette.current
    var enabled by remember {mutableStateOf(settings.enabled)}
    var provider by remember {mutableStateOf(settings.provider)}
    var hasKey by remember(provider) {mutableStateOf(settings.hasKey(provider))}
    var apiKey by remember(provider) {mutableStateOf("")}
    var region by remember(provider) {mutableStateOf(settings.region(provider))}
    var busy by remember {mutableStateOf(false)}
    var message by remember {mutableStateOf("")}

    Group("") {
        Toggle("Hiện Dịch trên thanh công cụ",toolbar,setToolbar)
        Separator()
        Toggle("Dịch trực tuyến",enabled) {enabled=it;settings.enabled=it}
    }
    Footnote("Khi bật và có API key, văn bản trong bảng Dịch được gửi khi bạn gõ đến nhà cung cấp đã chọn. Có thể phát sinh phí trên tài khoản API. Khi mất mạng hoặc dịch vụ gặp lỗi, bàn phím dùng gói ML Kit đã tải.")
    Group("NHÀ CUNG CẤP") {
        Choices(OnlineTranslationProvider.entries,provider,{it.label}) {
            if(!busy) {provider=it;settings.provider=it;message=""}
        }
    }
    Group("API KEY · ${if(hasKey)"ĐÃ LƯU" else "CHƯA LƯU"}") {
        BasicTextField(
            apiKey,{apiKey=it.take(256);message=""},
            Modifier.fillMaxWidth().padding(16.dp).semantics {contentDescription="API key"},
            singleLine=true,enabled=!busy,
            textStyle=TextStyle(color=palette.text,fontFamily=LumaFont,fontSize=17.sp),
            visualTransformation=PasswordVisualTransformation(),
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password,autoCorrectEnabled=false),
            decorationBox={field ->
                Box {
                    if(apiKey.isEmpty())Label(if(hasKey)"Nhập API key mới" else "Nhập API key",17,color=palette.secondary)
                    field()
                }
            }
        )
        val microsoft=provider==OnlineTranslationProvider.MICROSOFT
        if(microsoft) {
            Separator()
            BasicTextField(
                region,{region=it.take(40);message=""},
                Modifier.fillMaxWidth().padding(16.dp).semantics {contentDescription="Vùng Azure"},
                singleLine=true,enabled=!busy,
                textStyle=TextStyle(color=palette.text,fontFamily=LumaFont,fontSize=17.sp),
                keyboardOptions=KeyboardOptions(autoCorrectEnabled=false),
                decorationBox={field ->
                    Box {
                        if(region.isEmpty())Label("Vùng Azure, ví dụ southeastasia",16,color=palette.secondary)
                        field()
                    }
                }
            )
        }
        if(apiKey.isNotBlank() && !busy) {
            Separator()
            SettingsLink("Lưu API key","") {
                val selected=provider
                val key=apiKey.trim()
                val azureRegion=if(microsoft)region.trim().lowercase() else ""
                busy=true
                scope.launch {
                    val saved=withContext(Dispatchers.IO) {runCatching {settings.saveKey(selected,key,azureRegion)}.isSuccess}
                    if(saved) {apiKey="";region=azureRegion;hasKey=true}
                    message=if(saved)"Đã lưu API key." else "Chưa lưu được. Kiểm tra API key và mã vùng."
                    busy=false
                }
            }
        }
        if(hasKey && !busy) {
            Separator()
            SettingsLink("Xóa API key","") {
                val selected=provider
                busy=true
                scope.launch {
                    val removed=withContext(Dispatchers.IO) {runCatching {settings.deleteKey(selected)}.isSuccess}
                    if(removed) {apiKey="";region="";hasKey=false}
                    message=if(removed)"Đã xóa API key." else "Chưa xóa được API key."
                    busy=false
                }
            }
        }
    }
    if(message.isNotEmpty())Footnote(message)
    Footnote(if(provider==OnlineTranslationProvider.GOOGLE)
        "Dùng API key của dự án Google Cloud đã bật Cloud Translation API."
    else
        "Dùng key của Azure Translator. Nhập mã vùng nếu tài nguyên theo vùng hoặc dùng chung cho nhiều dịch vụ. Có thể để trống với tài nguyên Translator toàn cầu.")
    Footnote("Có thể tải trước gói ngoại tuyến từ danh sách ngôn ngữ trong bảng Dịch. Bản dịch chỉ vào ô nhập khi bạn bấm Chèn.")
}

@Composable private fun Group(title: String,content: @Composable ColumnScope.()->Unit) {
    val p=LocalPalette.current
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        if(title.isNotEmpty()) Label(title,13,false,p.secondary,Modifier.padding(start=16.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(p.surface),content=content)
    }
}
@Composable private fun Footnote(text: String) { Label(text,13,color=LocalPalette.current.secondary,modifier=Modifier.padding(horizontal=16.dp)) }
@Composable private fun Separator() { Box(Modifier.fillMaxWidth().padding(start=16.dp).height(.5.dp).background(LocalPalette.current.line)) }
@Composable private fun Chevron(right: Boolean,color: Color) {
    Canvas(Modifier.size(12.dp,18.dp)) {
        val path=Path().apply { if(right) { moveTo(size.width*.25f,1f);lineTo(size.width*.85f,size.height/2);lineTo(size.width*.25f,size.height-1) } else { moveTo(size.width*.8f,1f);lineTo(size.width*.2f,size.height/2);lineTo(size.width*.8f,size.height-1) } }
        drawPath(path,color,style=Stroke(width=2.dp.toPx(),cap=StrokeCap.Round))
    }
}
@Composable private fun SettingsLink(label: String,value: String,click: ()->Unit) {
    val p=LocalPalette.current
    Row(Modifier.fillMaxWidth().clickable(role=Role.Button,onClick=click).heightIn(min=52.dp).padding(horizontal=16.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Label(label,17,modifier=Modifier.weight(1f))
        if(value.isNotEmpty()) Label(value,16,color=p.secondary)
        Chevron(true,p.secondary)
    }
}
@Composable private fun Toggle(label: String,checked: Boolean,change: (Boolean)->Unit) {
    val p=LocalPalette.current
    Row(Modifier.fillMaxWidth().toggleable(checked,role=Role.Switch,onValueChange=change).heightIn(min=52.dp).padding(horizontal=16.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
        Label(label,17,modifier=Modifier.weight(1f).padding(end=12.dp))
        Box(Modifier.size(51.dp,31.dp).clip(RoundedCornerShape(18.dp)).background(if(checked) Color(0xff34c759) else p.line).padding(2.dp),contentAlignment=if(checked) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(27.dp).clip(RoundedCornerShape(14.dp)).background(Color.White))
        }
    }
}
@Composable private fun <T> Choices(values: List<T>,selected: T,label: (T)->String,choose: (T)->Unit) {
    val p=LocalPalette.current
    Column(Modifier.fillMaxWidth()) {
        values.forEachIndexed { index,value ->
            if(index>0) Separator()
            Row(Modifier.fillMaxWidth().selectable(value==selected,role=Role.RadioButton,onClick={choose(value)}).heightIn(min=52.dp).padding(horizontal=16.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                Label(label(value),17,modifier=Modifier.weight(1f))
                if(value==selected) Canvas(Modifier.size(20.dp)) {
                    val path=Path().apply { moveTo(size.width*.12f,size.height*.52f);lineTo(size.width*.4f,size.height*.79f);lineTo(size.width*.9f,size.height*.2f) }
                    drawPath(path,p.accent,style=Stroke(width=2.2.dp.toPx(),cap=StrokeCap.Round))
                }
            }
        }
    }
}
@Composable private fun Stepper(label: String,value: Int,min: Int,max: Int,step: Int,display: String,change: (Int)->Unit) {
    val p=LocalPalette.current
    Row(Modifier.fillMaxWidth().heightIn(min=72.dp).padding(horizontal=16.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end=8.dp)) { Label(label,17);Label(display,14,color=p.secondary) }
        Row(Modifier.clip(RoundedCornerShape(8.dp)).background(p.background)) {
            for(plus in listOf(false,true)) Box(Modifier.size(48.dp).semantics { contentDescription="${if(plus) "Tăng" else "Giảm"} $label" }.clickable(enabled=if(plus) value<max else value>min,role=Role.Button) { change((value+if(plus) step else -step).coerceIn(min,max)) },contentAlignment=Alignment.Center) {
                Canvas(Modifier.size(18.dp)) {
                    val color=if(if(plus) value<max else value>min) p.accent else p.secondary
                    drawLine(color,Offset(0f,size.height/2),Offset(size.width,size.height/2),2.dp.toPx(),StrokeCap.Round)
                    if(plus) drawLine(color,Offset(size.width/2,0f),Offset(size.width/2,size.height),2.dp.toPx(),StrokeCap.Round)
                }
            }
        }
    }
}
@Composable private fun TrialField(label: String,type: Int,options: Int=EditorInfo.IME_ACTION_NEXT,minHeight: Int=56) {
    val p=LocalPalette.current
    val requester=remember { BringIntoViewRequester() }
    val scope=rememberCoroutineScope()
    var editor by remember { mutableStateOf<EditText?>(null) }
    var focused by remember { mutableStateOf(false) }
    val imeBottom=WindowInsets.ime.getBottom(LocalDensity.current)
    fun revealCaret(edit: EditText) {
        if(!edit.hasFocus())return
        edit.post {
            val layout=edit.layout ?: return@post
            val offset=edit.selectionStart.coerceIn(0,minOf(edit.length(),layout.text.length))
            val line=layout.getLineForOffset(offset)
            val left=layout.getPrimaryHorizontal(offset)+edit.totalPaddingLeft-edit.scrollX
            val top=layout.getLineTop(line)+edit.totalPaddingTop-edit.scrollY
            val bottom=layout.getLineBottom(line)+edit.totalPaddingTop-edit.scrollY
            scope.launch { requester.bringIntoView(androidx.compose.ui.geometry.Rect(left,top.toFloat(),left+2f,bottom.toFloat())) }
        }
    }
    LaunchedEffect(imeBottom,focused) { if(imeBottom>0 && focused)editor?.let(::revealCaret) }
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Label(label,14,true,p.secondary)
        AndroidView(factory={ context -> EditText(context).apply {
            editor=this
            inputType=type;imeOptions=options;hint=label;contentDescription=label
            textSize=17f;minLines=if(minHeight>56) 3 else 1
            typeface=resources.getFont(R.font.inter_keyboard)
            val density=resources.displayMetrics.density
            setPadding((16*density).toInt(),(12*density).toInt(),(16*density).toInt(),(12*density).toInt())
            isSaveEnabled=false
            setAutofillHints(null)
            onFocusChangeListener=android.view.View.OnFocusChangeListener { _,hasFocus -> focused=hasFocus;if(hasFocus)revealCaret(this) }
            addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> revealCaret(this) }
            addTextChangedListener(object: android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?,start: Int,count: Int,after: Int) {}
                override fun onTextChanged(s: CharSequence?,start: Int,before: Int,count: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) { revealCaret(this@apply) }
            })
            background=GradientDrawable().apply { cornerRadius=12*resources.displayMetrics.density }
        } },update={ edit ->
            edit.setTextColor(android.graphics.Color.argb(255,(p.text.red*255).toInt(),(p.text.green*255).toInt(),(p.text.blue*255).toInt()))
            edit.setHintTextColor(android.graphics.Color.argb(255,(p.secondary.red*255).toInt(),(p.secondary.green*255).toInt(),(p.secondary.blue*255).toInt()))
            (edit.background as GradientDrawable).setColor(android.graphics.Color.argb(255,(p.surface.red*255).toInt(),(p.surface.green*255).toInt(),(p.surface.blue*255).toInt()))
        },modifier=Modifier.fillMaxWidth().heightIn(min=minHeight.dp).bringIntoViewRequester(requester))
    }
}
