# Quyết định kỹ thuật

## 2026-12-05
- Tên làm việc: Luma Keyboard, package `dev.luma.keyboard`; có thể đổi trước phát hành.
- Native Kotlin; IME dùng Custom View để kiểm soát hitbox và không tái tạo Compose theo từng lần chạm.
- Compose Foundation cho cài đặt; tránh Material theme, không font/icon/tài sản độc quyền Apple.
- DataStore Preferences chỉ lưu cấu hình và emoji gần đây. Không từ học/clipboard history. Theo yêu cầu mới viết tay Hanzi: ML Kit có Internet cho model và gửi metrics SDK; công bố trong app, không gửi văn bản/nét viết để nhận dạng đám mây.
- Min SDK 26, compile/target SDK 35 cho bản cài cá nhân; kiểm tra lại target API trước phát hành Play.
- Không hứa độ chính xác/độ trễ như iPhone nếu chưa có đo đạc trên Redmi.
- Kết quả tìm design system tổng quát trả về landing page/teal, không phù hợp; không áp dụng. Dùng màu trung tính, phím rounded và thanh gợi ý gọn theo yêu cầu; UX query bổ sung chỉ tham khảo feedback và input types.
- Người dùng xác nhận mặc định Telex; phiên bản Android/HyperOS chưa được cung cấp.
- Người dùng nhấn mạnh app tùy chỉnh cũng giống iPhone: thay landing/hero bằng navigation + inset grouped rows, công tắc, checkmarks và màn hình con; triển khai bằng Compose Foundation.
- Không triển khai R&D tiếp trước nghiệm thu IME thật. Robolectric kiểm tra adapter với EditText, touch và renderer, nhưng không thể chứng minh binder/lifecycle giữa app hoặc latency thiết bị.
- 2026-12-05: UTP gặp HyperOS từ chối test APK và cleanup gỡ main app; đã cài lại và dùng physical tap fixture, không lặp UTP trên máy cá nhân. 17 checks + stress 120 phím đạt nội dung, frame timing còn cần profile. Không thay cấu hình bảo mật/refresh rate của người dùng.
- 2026-12-05: Người dùng gửi ảnh Messages và bộ ảnh Notes/Settings, nhấn mạnh ngoại hình trước. Lấy bộ ảnh mới làm chuẩn phong cách; ảnh Messages dùng đo tỷ lệ 375pt. Không sao chép toolbar của app host, không coi ám tím camera là màu theme chuẩn.
- Font Inter 400 (nguồn Google Fonts/Inter, SIL-OFL) đóng gói để hình chữ không phụ thuộc font Xiaomi; giấy phép kèm APK và đọc được trong app. Không dùng SF của Apple. Tỷ lệ portrait scale theo chiều ngang, function sáng hơn và Return dùng icon khi xuống dòng.
- Theo hai ảnh mới, mặc định SYSTEM và cập nhật trực tiếp khi đổi uiMode. Ngang dùng row36dp mặc định, header32dp/footer30dp, board tối đa620dp căn giữa và tạm bỏ một tay; không fullscreen editor.
- Trung dùng decoder AOSP PinyinIME Apache2 với dictionary thật, JNI worker tuần tự, sửa wire uint32 trên LP64, không userdict/học từ. Nhật hiện chỉ Romaji→Kana; không gọi là Kanji converter.
- Vuốt dùng DTW đường chạm + tần suất wordfreq3.1.1/CC BY-SA4.0 của Robyn Speer, 8 corpus đóng gói. Không gọi danh sách phím bị lướt qua là decoder.
- Viết tay Hanzi chỉ xuất hiện khi đang dùng tiếng Trung, theo sửa rõ của người dùng. Chuyển ngôn ngữ/field đóng pad và bỏ callback cũ. Chỉ chọn model Giản thể/Phồn thể. SDK19 bắt buộc preContext: truyền chuỗi rỗng để không đọc nội dung editor; đã sửa crash phát hiện bằng thử thật.

## Bổ sung theo8 ảnh Gboard — 0.2
- Người dùng yêu cầu các mục trong ảnh có tác dụng thật, tiếp tục giữ ngoại hình iPhone. Brief-gboard-options cho phép mở rộng app/engine/settings/permissions và tài liệu.
- Bổ sung DataStore cho từ điển tự thêm và lịch sử clipboard opt-in theo yêu cầu mới. Không học từ nội dung gõ; sensitive/password/incognito không capture. Tối đa20mục thường+20ghim; mục thường TTL1giờ, ghim đến xóa.
- Sửa lỗi offline dùng wordfreq8 lexicon đã có nguồn, edit-distance/prefix và ranking tần suất; không gọi là prediction câu. Cần queue phím ở boundary khi worker chưa xong để gõ nhanh không bỏ correction. Delete hoàn tác bằng exact-suffix + selection guard.
- Android spellchecker vi/en là provider do người dùng tự chọn, grammar chỉ quy tắc lặp từ và một số mẫu Anh; không công tắc giả hoặc tuyên bố ngang Gboard. Kiểm tra binder trên Redmi đã trả đúng typo và grammar flags.
- Redmi không có SpeechRecognizer on-device. Dùng Vosk0.3.75 và JNA5.18.1; native decoder/mic local, không cloud fallback. Mô hình Việt nhỏ0.4Apache2 kèm app; 12smallmodelApache2 khác tải explicit từ upstream. Không audio upload/log/storage. RECORD_AUDIO chỉ xin khi người dùng chọn; stop/cancel/hide/change field đóng engine và chặn callback cũ.
- Gói giọng nói làm APK debug cả2ABI tăng lên khoảng86MB. Model Việt giải nén khoảng53MB lần đầu; giấy phép/nguồn/SHA được đóng gói. Chưa đồng nhất chất lượng mọi ngôn ngữ hoặc nhận dạng câu nói thật chỉ bằng kiểm tra silence/model-load.
- Quyền ảnh Android14+ dùng READ_MEDIA_VISUAL_USER_SELECTED; chỉ query dữ liệu được phép, UI nói rõ chọn ảnh hạn chế sẽ không tự thấy screenshot chưa được cho phép.

## OPPO/ColorOS16 phát hiện khi thử thật
- PLG110/MT6993 là FindX9Pro/Dimensity9500 theo OPPO; máyADB thực1080x2354/480dpi, không dùnggeometryRedmi1280x2772.
- AndroidIME nhận captionBar insets chứa nút hide/switch; ColorOS132px lớn hơngesturestrip48px. Root phảipadding maxnav/caption/cutout, không cố ẩn nút hệ thống. AOSP NavigationBarController cũng dùngcaptionBar để mô tả vùngnày; no hiddenAPI.
- ColorOS tự dùng securekeyboard trongpassword, không tắt hoặc tự gõ/bypass để testLuma. Report tách rõ không nghiệmthuLuma passwordtrênmáynày.
- User feedback voicekém/lag/UIthô là việc chưa đạt, không gọiprototype fullGboard. Sherpa/VietASRApache2 thử trongwork/nativebenchmark trước khi thay; VoskVN78MB công bốWER bằng32MB nên không đổi lớn để quảng cáoaccuracy.

## Voice/UI0.3 sau benchmark OPPO
- Chọn VietASR70k Zipformer int8 Apache2 cho tiếng Việt, Sherpa-ONNX2.0.3 và Silero VAD/MIT. Giữ Vosk cho12ngônngữkhác. Thư viện AAR từ official release có SHA trong VOICE-NOTICE. Không dùng modelNC-ND; không bundle WAV benchmark.
- Benchmark cùng3WAV upstream trên OPPO (không mic): Vosk per-recognizer+decode2616–3315ms; Sherpa đã nạp42–78ms, model-load836ms. Đây không phải WER hoặc đảm bảo câu nói người dùng. PCM/VAD production với partials mất87–297ms/clip1.55–3.74s, load881ms; kết quả vẫn cần nghiệm thu microphone thật.
- Nạp model trước khi nghe nếu đã được cấp quyền, tạo/dừng recorder/native ởIO; cancel token+AtomicBoolean trước cleanup. Đóng field/IME giải phóng trên IO sống qua service cancellation, không lưu audio; bộ đệm13giây có giới hạn và xóa khi reset.
- Tách corpus word-advice khỏi DTW templates, chỉ dựng glide khi cần và reuseTelex/VNI. Theme/panelpalette cache, không tạo lại drawable/font mỗi phím. VoicePanel mộtCTA, headerABC, partial/state rõ, layout riêng ngang và tôn trọng reduced motion.
- Flick-down giữ corridor dọc trước24dp; glide trước đó bắt ở18dp và tranh thao tác. Test dùng chuỗiMOVE nhỏ, không chỉ nhảy mộtMOVE qua ngưỡng.

- Kiểm tra tiếp sau mở khóa: ForceDark tắt ởIMEroot/AppTheme29+,8glyphchecks fixture/product sáng-tối đạt; frameprofile446frames/jank14.57%/p9515ms còn biến động so lượt7.94%. Không gọi tối ưu đã đạt chỉ dựa số đo tổng editor+IME.

## User yêu cầu học thói quen (2026-12-05)
Được phép triển khai automatic personalization sau khi opt-in, chỉ trên máy; không dùng cloud/federated uploads. Có tắt/xóa riêng dữ liệu học, bỏ qua trường riêng tư và NO_SUGGESTIONS, không thu clipboard/voice/câu thô. Không đổi quyền riêng tư âm thanh/nét viết. Ưu tiên sửa engine Vietnamese trước rồi triển khai lát học→xếp hạng→xóa có test.

##2026-12-05 — Dịch trên máy và bảng gọn0.5.1
User yêu cầu dịch nhưGboard, rồi yêu cầu thu gọn layout. Chọn MLKitTranslation17.0.3 sau kiểmtra officialdocs/terms/attribution, model tải explicit WiFi/current; không cloud API/text upload/history. SeparateEditableInputConnection/InputSession cho nguồn; resultversion+editorgenerationguard, chỉInsert/Returncommit. UI hai hàng gọn, không dành khoảngtrống kếtquả, Chèn/Tải/Hủy chungtoolbar, preview28dpcóofficialbadge và mở rộng khi chạm. Không giữdraft qua app tạo fieldmới. User không yêu cầu publish bản mới; chỉ build/ký/cài release cùng khóa.

##2026-12-06 — Dịch kiểu Gboard 0.6.0
User chê dịch offline "cùi bắp" (chất lượng, phải bấm Chèn, ô chật, chọn ngôn ngữ) và chọn: online khi có mạng, offline khi mất mạng. Online dùng Google Cloud Translation v2 chính thức với API key do user tự nhập (opt-in, mặc định tắt; key ở SharedPreferences riêng, backup tắt; gửi qua header X-Goog-Api-Key kèm X-Android-Package/Cert để key giới hạn Android dùng được). Không dùng endpoint không chính thức. Lỗi key/quota/mạng → fallback ML Kit. Offline tách câu + cache. Bản dịch ghi live vào ô của app dạng composing (thay quy tắc cũ "chỉ chèn khi bấm Insert"); nguồn vẫn ở editor riêng, không lọt vào host. App tự chốt composing (đổi con trỏ/gửi tin) → panel xóa nguồn, không sửa text đã chốt.

##2026-12-06 — Gõ không gạch chân kiểu Laban 0.6.1
User muốn chữ đang gõ không bị gạch chân như Laban Key. Từ Telex/VNI (và từ Latin có gợi ý, từ vuốt) giờ commit thẳng; mỗi phím chỉ xóa phần đuôi khác nhau rồi commit lại trong batch edit, và chỉ khi getTextBeforeCursor khớp đúng chữ Luma đã viết (không có vùng chọn). Lệch (con trỏ dời trước khi onUpdateSelection tới, host tự sửa chữ, web view hạn chế) → không bao giờ ghi đè chữ cũ, khóa chế độ trực tiếp cho ô đó đến khi đổi ô, ký tự đang gõ bắt đầu từ mới bằng composing. Raw/URL/email/mật khẩu không dùng direct. onUpdateSelection kiểm chữ trước con trỏ thay vì so vị trí tuyệt đối vì cập nhật vị trí tới bất đồng bộ (vị trí cũ sẽ reset nhầm). Giữ composing cho: Pinyin/Kana (cần vùng chuyển đổi), bản dịch ghi vào host (bảng dịch thay cả câu liên tục, composing an toàn hơn), và tắt đánh dấu sai chính tả bằng SuggestionSpan khi đang gõ trực tiếp (span cần composing). Có công tắc Cài đặt để quay về cách cũ. Bổ sung: ô raw (TYPE_NULL) cũng dùng đường trực tiếp bằng key event (DEL theo code point + ký tự), không bao giờ composing; vì nhiều ô raw không đọc được chữ, kết quả đọc rỗng được tin, còn đọc ra chữ khác thì dừng sửa. Vùng chọn ngay sau từ (trình duyệt tự điền) không làm mất từ đang gõ.

##2026-12-06 — Công thức chạm phím thông minh
User nhắc iOS mở rộng vùng chạm vô hình theo ký tự kế tiếp. Giữ mô hình Bayes có mỏ neo (giao diện không đổi; tâm phím luôn đúng phím; chỉ nới tối đa một phần phím lân cận). Thêm xác suất chữ đầu từ và tính đồng bộ lúc chạm (trước đây bị xóa mỗi phím rồi tính bất đồng bộ). Tham số chọn bằng mô phỏng nhiễu Gaussian vòng kín trên từ điển, mục tiêu phạt nặng chạm đúng bị đổi sai. English dùng bộ mạnh hơn; Telex/VNI giữ bộ cũ vì bộ mạnh chỉ lợi 0.06 điểm nhưng gấp đôi số chạm bị hỏng. Chưa học độ lệch riêng người dùng (cần thiết kế quyền riêng tư). Chi tiết: docs/systems/smart-touch.md.
