# Lộ trình Luma Keyboard

Nguồn: hai bản yêu cầu tại `docs/requirements/`; bản master bổ sung được ưu tiên.
`[ ]` chưa làm · `[~]` đang làm · `[x]` đã build và kiểm chứng theo phạm vi ghi trong STATUS.
Tiến độ mới nhất:0.5.1/code14 release đã cài Redmi;120unit/build/lint đạt, dịch gọn sáng/tối/dọc/ngang và chèn thật đạt,19Telex native ở0.5.0, học/lưu/gợi ý/xóa và sizing controls đã chạy máy. OPPO SMS native sau sửa để user thử sau.

Đã chạy chạm thật trên Redmi, theme live và xoay dọc/ngang trong fixture; lượt0.2 bổ sung các nhóm chức năng từ8ảnh Gboard. Ma trận ứng dụng, micro câu nói thật, quyền screenshot, hiệu năng, một tay trên máy và accessibility vẫn cần nghiệm thu riêng.

## Giai đoạn 0 — Nền tảng
- [x] Kiến trúc, dự án Kotlin/Gradle, bộ test tự động và build APK.
- [x] IME đăng ký hệ thống, onboarding kích hoạt, trường thử nghiệm và vòng đời InputConnection (đã bật/chọn bằng ADB và chạy editor thật; chưa nghiệm thu mọi app).
- [x] Kiểm thử chạm thật trên Redmi; chỉnh tỷ lệ chữ/phím, bóng, Shift và bỏ header/bánh răng theo phản hồi giao diện chưa giống iPhone (2026-12-05).

## Giai đoạn 1 — Gõ và giao diện
- [x] Theo phản hồi mới: Enter thường cũng nền xanh, icon/chữ trắng trong cả theme; giữ hành vi Return/Search/Send/Done theo ô nhập. Bản0.2.1 build/68tests/lint đạt; Redmi6/6 checks Enter/Search xanh sáng-tối và Enter xuống dòng đúng. Cài đè thành công.
- [~] Ngôn ngữ tích hợp và phương thức nhập: catalog bật/tắt, Nga/Cyrillic và Latin, Nhật/Kana, Trung/Pinyin decoder thật, viết tay Hanzi bằng model cục bộ; không báo parity Gboard nếu chưa đủ corpus/engine.
- [x] Xoay ngang: chiều cao gọn, không fullscreen editor, Redmi dọc→ngang→dọc giữ text, cả hai theme live và vùng viết tay ngang; căn giữa một tay đã kiểm tra bounds cục bộ. Phạm vi native fixture, chưa mọi app/tablet.
- [~] Bám ảnh iPhone do người dùng gửi: đã nền sáng/Inter/tỷ lệ375pt/Shift-Delete spacers/Return icon/function sáng, chụp trực tiếp Redmi; còn thanh gợi ý/mic và feedback visual trước khi kết luận giống.
- [~] Custom View QWERTY/số/ký hiệu, sáng/tối, shift/caps lock, hit testing và popup (Caps/popup đã test Redmi; theme/một tay còn cần mở rộng).
- [x] Engine Telex/VNI: dấu thanh, nguyên âm, hoàn tác, xóa, kiểm thử tổ hợp và dữ liệu sai (JVM; mở rộng corpus còn ở nghiệm thu thiết bị).
- [~] Nhập liệu an toàn: selection/composition, mật khẩu, email/URL, số/điện thoại, enter/search (password/PIN/email/URL/decimal/multiline đã test Redmi; còn selection/search/phone).
- [~] Giữ Space di chuyển con trỏ, giữ Delete lặp, double-space period, viết hoa, âm/rung (gesture/delete/caps đã test Redmi; cảm giác rung/âm chưa nghiệm thu).
- [x] Compose settings + DataStore: chiều cao, cỡ phím, theme, ngôn ngữ, feedback, một tay; navigation/grouped lists/công tắc phong cách iPhone. Build/render và điều hướng thật trên Redmi; lưu scroll riêng từng trang. Độ giống/cảm giác còn cần người dùng đánh giá.
- [x] Emoji Unicode theo nhóm, gần đây và tìm kiếm cục bộ:0.4thanh10nhóm/cuộn ngang; OPPO13checks nhóm/recents/tìmAnh và6checks tìmViệt/ABC ởsáng-tối,99unit/build/lint đạt. Skin-tone picker riêng còn trong backlog.

## Giai đoạn 2 — Hỗ trợ nhập liệu
- [x] Theo ảnh Gboard — tùy chọn phím/giao diện/thao tác đã nối vào renderer/InputSession/DataStore: hàng số thường/mật khẩu, emoji/globe/comma/period, font/cỡ chữ/emoji, long-press/flick/độ nhạy/thời gian, âm lượng, punctuation-space/apostrophe-return, khóa hoa/delete-word. Build/lint và54 tests đạt; Redmi hàng số/flick/comma-space3/3. Chưa nghiệm thu cảm giác mọi cấu hình trên máy.
- [x] Theo ảnh Gboard — từ điển cá nhân/shortcut CRUD, suggestions/correction/undo/spelling dùng lexicon thật; provider Android Luma và grammar quy tắc cơ bản Việt/Anh. Build/lint +corpus Helo→Hello đạt; Redmi correction/undo/shortcut4/4 và Android spellchecker binder spelling/grammar flags đạt. Chưa ngang chất lượng Gboard.
- [x] Theo ảnh Gboard — clipboard text/image, gợi ý/entity, pin/xóa/TTL1giờ; mặc định tắt, bỏ sensitive/password/incognito, screenshot theo quyền ảnh. Build/lint +66 tests; Redmi dải gợi ý/panel dán text và PNG content URI đọc thật đạt. Chưa thử ảnh sang mọi app hoặc quyền screenshot.
- [~] Theo ảnh Gboard — giọng nói đã tích hợp Vosk offline, permission theo thao tác người dùng, start/stop/cancel và generationguard; Việt VietASR int8 (~56MB nén) kèm app,12pack tải explicit. Build/lint/68tests và nativeARM64Model+PCMdecoder đạt. Redmi ON_DEVICE=false/thiếu TTS Việt offline; người dùng đã thử giọng thật và xác nhận hài lòng ngày2026-12-05; chưa benchmark mọi phươngngữ/nhiễu/Bluetooth.
- [~] Hoàn tất kiểm tra media: PNG đã dán qua InputConnection image/png thật; quyền ảnh full/selected Android14+ có code/UI, chưa nghiệm thu permission/screenshotflow trên ảnh máy cá nhân. Kết quả đã đóng gói.
- [ ] Menu giữ globe/emoji kiểu ảnh: Settings/Emoji/ngôn ngữ và nút một tay trái/giữa/phải, chọn là có tác dụng và menu đóng.
- [~] Text Replacement: dictionarymanualCRUD/shortcut đã triển khai; Việt/Anh thay tại Space và undo, không password/email/URL; Redmi btw→LumaPhrase đạt. Còn thống nhất undo/boundary cho nhánh CJK.
- [x] Enable Caps Lock: công tắc đã nối service, tắt chặn double-tap và bỏ khóa đang bật, giữ Shift một lần; build/tests prefs+caps/session, caps mặc định chạm thật đạt. Chưa nghiệm thu mọi tổ hợp cấu hình trên máy.
- [ ] Smart Punctuation: dấu ngoặc kép/gạch theo ngữ cảnh, undo và loại trừ URL/email/code, có kiểm thử.
- [ ] Show Math Results: parser offline có giới hạn, candidate kết quả chèn được; không eval mã.
- [ ] Gợi ý/sửa lỗi/dự đoán offline với từ điển có nguồn và benchmark chất lượng.
- [~] Thanh ba gợi ý/công tắc đề xuất-tự sửa-chính tả độc lập đã có candidate thật/commit/undo; corpus Helo và Redmi đạt. Còn benchmark chất lượng và prediction câu.
- [~] Glide Typing: đã DTW+frequency, wordfreq8 corpus, worker và candidate; Redmi vuốt Hello/Chào đạt. Cần benchmark độ chính xác Việt/Anh và hiệu năng trước nghiệm thu.
- [x] Delete Slide-to-Type by Word: xóa nguyên từ vừa vuốt chưa chấp nhận hoặc xóa codepoint theo công tắc; sau Space trở về xóa grapheme. JVM/RedmiHello→Delete đạt, công tắc đã lưu/nối InputSession.
- [x] Phân tích giọng nói offline Android/HyperOS/quyền riêng tư: ON_DEVICE=false nên chọn Vosk/local, mô hình/licence/SHA rõ, mic explicit và không cloud fallback; native model chạy thật. Nghiệm thu câu nói theo mục voice riêng.
- [ ] Sticker cá nhân offline khi editor hỗ trợ commitContent; không tải GIF/sticker mạng trong bản đầu.

## Giai đoạn 3 — Nghiệm thu
- [x] Sửa gõ có dấu trong Tin nhắn mặc định OPPO: đã xác nhận0xac041/0x44000004 và baseline tieengs literal; sửa policy short-message compose,106tests/build/lint đạt, cài0.4.3OPPO. User yêu cầu để họ thử sau, không chạm draft đang có nội dung. Tiếp tục cùng đợt rà soát bảng chuyển dạng Telex/VNI (lấmw→lắm, dấu mũ/râu/trăng, d/đ, thứ tự linh hoạt), giữ rào cản nhạy cảm; 109tests release/build/lint đạt (0lỗi13cảnh báo), bảng chuyển shape/6tone/case/restore/undo đã kiểm tra; native SMS sau sửa còn chờ user, không đánh dấu đã chạy máy thật.
- [x] Sửa Telex theo phản hồi: yeue và yeeu cùng ra yêu; kéo dài i trong lộiiiii không làm chạy dấu sang cuối. Hỗ trợ các cặp nguyên âm có dấu mũ hợp lệ, giữ escape/backspace/VNI/re-edit, build/test/lint release đạt103/103 và0lỗi13cảnh báo; Redmi13/13 gõ thật đạt, đã cài0.4.2release ký cùng khóa và xác minh SHA/bảo toàn dữ liệu. Không tự publish lượt này.
- [x] Theo yêu cầu mới: nâng Redmi Turbo4Pro vừa kết nối từ0.2.1debug lên0.4.1release bằng migration+r, không uninstall; version/non-debug/SHA APK/firstInstallTime giữ nguyên đã xác minh, mở Settings và chọn Luma mặc định. Chỉ nghiệm thu cài/nâng cấp/khởi động/chọn IME, chưa benchmark gõ/voice mới.
- [x] Tối ưu0.3.1: WordSuggestions có index/cancel/constant-memory edit1, batch editor, cache render/candidate-only updates, giữ pointer qua đổi pager và reuseDTW buffers.81tests/lint/unsigned release build đạt; OPPO3×120phím trước/sau đúng, layout rebuild120→0, median keyp95=11.40→10.53ms, IME missed deadlines22.98%→16.91% trong controlleddebugreplay. Còn jank/không coi mượt iPhone; giữ voice người dùng xác nhận đã hài lòng.
- [x] Theo giải thích mới của người dùng: giải mã điểm chạm theo vị trí + xác suất ký tự kế tiếp, độc lập dải gợi ý; chỉ điều chỉnh sát ranh giới, giữ tâm phím và phím chức năng, Telex/VNI đúng và bỏ qua trường nhạy cảm. 87tests/build/lint và OPPO7/7: sửa biên e/r, g/h sauT, Telexs/d; tắtgợiý vẫnhoạtđộng, off/center/email literal. Mô phỏngclosedloop15360touch giảm lỗi trên cụmđãchọn nhưngcóđổi nhầm; không gọi ngang iOS/humanaccuracy.
- [x] Theo ví dụ mới: sau gõ viề+dấu cách, xóa dấu cách rồi s phải thành viế; mở lại vùng soạn thảo từ Việt an toàn sau xóa/đặt con trỏ, Telex/VNI/Unicode, không nhân đôi hoặc xóa nhầm; 96tests/lint/debug+unsignedrelease build đạt, OPPO11/11 gồm đúngviềSpaceDelete+s→viế vàVNI, lặpDelete vẫn xóagrapheme, giữprefix/suffix, email/URLliteral.
- [x] Tối ưu lượt vẽ cuối: cache lớp phím tĩnh bằng RenderNode API29+, chỉ vẽ lại phím đang nhấn/dải gợi ý; fallback API26/software, giữ nguyên màu/kích thước/touch. Đã build/lint/97tests, OPPO8/8 glyph/pressed checks và3×120phím đúng; IMEdeadline22.98%→9.80%, drawp95median3.98→1.34ms (lượt cuối deadline16.38%; lượt trước9.80%); QA toàn luồng có kết quả riêng.
- [x] Theo yêu cầu mới: khi xoay ngang dùng hết chiều rộng qua vùng camera; cửa sổ IME cho phép display cutout, bỏ padding cutout ngang nhưng giữ caption/navigation, mở rộng hàng phím trên điện thoại và kiểm tra hai hướng xoay trên OPPO.
- [x] Kiểm thử OPPO FindX9Pro/Dimensity9500: cài đè0.3.0,38/38 checks/quan sát fixture thật (Telex/VNI/emoji/correction/clipboard/PNG/Pinyin/Kana/Nga/glide/theme/ngang/nativeASR). Password là OEMsecurekeyboard takeover, không test Luma password; mic câu thật và ma trận app tách ở mục còn mở. Báo cáo docs/qa/STATUS-0.3.0.md.
- [x] OPPO ColorOS16: ImeInsetFrame dành chỗ cho captionBar/navigation/cutout cho mọi panel, hết đè globe/mic. Build/70tests/lint đạt; ảnh OPPO và chạm globe→VNI/mic→panel đúng, hệ thống còn nút ẩn/đổi IME riêng. QA tổng tiếp tục mục OPPO.
- [x] Theo yêu cầu mới: tìm emoji/icon thuận tiện — ô tìm48dp ở đầu bảng, kính lúp/nút X, ABC, xếp hạng kết quả ngắn sát từ khóa; không gửi query vào editor. Build/lint71tests đạt; OPPO4/4 keywordheart/cuoi, querykhônglọt và chènemoji đúng. Còn polish chung theo mục chất lượng.
- [~] Chất lượng theo phản hồi voice/lag/UI:0.3 VietASR/Sherpa+VAD Việt, IO/prewarm/cancel guards, cache palette và lazy glide, màn voice/emoji mới;76tests/lint0lỗi, OPPO11voiceUI+4emoji và PCM3WAV đạt. Flick-down tranh glide đã sửa/chạy thật. Profile cuối446frames,p95=15ms,jank14.57% (lượt trước7.94%); còn jank, micro câu thật và đánh giá ngoại hình nên chưa nghiệm thu mượt/đúng như iPhone. ForceDark=false ở rootIME/AppThemeAPI29+: OPPO xác minh8/8 pixelchecks Shift/Return đều hiện sáng-tối ở fixture và trangGõthử, ảnh thực tế đã xem.
- [~] Nghiệm thu nhóm Gboard mới: correction/undo/shortcut/provider, clipboard text/PNG và native voice engine đã đạt;39checks vật lý/quan sát trong lượt0.2. Còn micro câu nói thật/quyền screenshot, corpus chất lượng và nhiều app.
- [ ] Ưu tiên profile frame timing trên Redmi: baseline debug/fixture 546 frames, janky 145 (26.56%), p95 20ms. Tách chi phí editor/IME/refresh rate trước tối ưu; chưa đạt tiêu chí mượt như iPhone.
- [ ] Kiểm thử IME chạy thật trên emulator: ô nhập, chuyển app, xoay, con trỏ, emoji, mật khẩu.
- [ ] Kiểm thử Redmi Turbo 4 Pro/HyperOS: độ trễ, rung, gesture insets, pin, gõ liên tục.
- [ ] Kiểm thử Samsung/Pixel/Xiaomi nhiều API, WebView, messaging và trình soạn thảo.
- [ ] TalkBack virtual keys, font lớn, landscape, một tay và reduced motion.
- [ ] Đo cold start/frame time/CPU/memory và regression, so sánh iPhone với người dùng.
- [ ] Hoàn thiện layout date/time riêng, skin-tone picker emoji và autofill inline; hiện chưa có.

## Giai đoạn 4 — Phát hành nếu cần
- [x] Theo yêu cầu chia sẻ bản build: đăng GitHub Release v0.4.1 với APK release đã ký và SHA256, hướng dẫn cài, xác minh asset công khai; không đưa khóa/sourcezip chứa ghi chép riêng lên. Đã publish https://github.com/daitn02/luma-keyboard/releases/tag/v0.4.1 (latest),2assets APK/SHA256 khớp digest máy chủ, tải anonymous HTTP200 và tag đúng commit.
- [x] Người dùng yêu cầu đưa full source lên GitHub công khai: rà soát secrets/quyền riêng tư/giấy phép, giữ đủ app+native+assets+tests để build, loại khóa ký và dữ liệu máy cá nhân, kiểm tra từ cây Git sạch (sửa test screenshot tự tạo thư mục, không phụ thuộc thứ tự), rồi tạo repo/push và xác minh public. Repo https://github.com/daitn02/luma-keyboard, nhánh main,209files; anonymousAPI/tree khớp Git index, clean-build99tests/lint đạt.
- [x] Người dùng yêu cầu bản release dùng hằng ngày:0.4.1 không debug/test fixture, khóa ký riêng, nâng cấp không gỡ dữ liệu; kiểm tra release trên OPPO và giao APK đã ký. QA phát hiện ô Gõ thử bị che ở landscape, thêm bring-into-view theo caret và nhãn phiên bản đúng build trước khi chốt.99release tests/lint0lỗi13cảnh báo, OPPO10/10 gõ/UI và3/3 voice quan sát/check đạt, APK ký mới/cài khớp SHA và firstInstallTime không đổi. Chưa tuyên bố đủ tính năng Gboard hoặc đã nghiệm thu mọi máy; không publish cửa hàng.
- [ ] Rà soát chính sách Play hiện hành, ký release bằng khóa của người dùng và privacy disclosure.
- [ ] Release AAB, listing và ảnh chụp thiết bị; chỉ publish khi người dùng yêu cầu.

## Assets
| Tài sản | Nguồn | Trạng thái |
|---|---|---|
| Phím và icon | Canvas/vector tự triển khai | Đang làm |
| Emoji | Unicode, font Android của thiết bị | Đang làm |
| Font | Inter 400 (SIL-OFL), đóng gói; không dùng SF của Apple | Đã tích hợp |
| Từ điển thương mại | Cần chọn nguồn/licence và đo chất lượng | Chưa có |

## Ngoài bản đầu theo master prompt
- GIF/sticker trực tuyến: chưa tích hợp; cần phân tích nhà cung cấp, chi phí và dữ liệu gửi đi.

- [x] Theo yêu cầu mới: thanh nhóm emoji bấm trực tiếp (biểu cảm, cử chỉ/người, động vật, đồ ăn…), nhóm đang chọn rõ, cuộn ngang nhóm còn lại; tìm kiếm/ABC/Delete vẫn thuận tiện;99tests/build/lint đạt, OPPO13/13 nhóm+6/6 tìm Việt/ABC sáng-tối đạt.

- [ ] Theo ảnh thanh công cụ: gom cài đặt/clipboard/micro thành menu công cụ thuận tiện; menu ô vuông/sticker/GIF hiện chưa có. Người dùng mới hỏi tình trạng, chưa triển khai dịch vụ GIF mạng.

## Gợi ý và học thói quen cục bộ — user yêu cầu sau sửa bộ gõ
113tests/build/lint release đạt; model/store/epoch/optout/clear/normalization/ranking/case/language/privacy đã chạy JVM/Robolectric. Native và hiệu năng sẽ kiểm chứng trên gói tích hợp; chưa tuyên bố chất lượng Gboard.
- [x] Lát chạy đầu: model từ/từ-kề có giới hạn, opt-in và xóa dữ liệu; học từ đã chốt an toàn, xếp hạng gợi ý theo tần suất/ngữ cảnh, không học password/incognito/NO_SUGGESTIONS/email/URL/paste/voice, không lưu câu thô hoặc gửi mạng. Kiểm tra học→gợi ý→xóa và lưu qua khởi động.
- [x] Nâng chất lượng gợi ý Việt/Anh: không phân biệt hoa thường khi khử trùng, ưu tiên chữ/từ đang gõ và dấu tiếng Việt, tách completion/correction/next-word; test corpus và tránh tự sửa quá tay.
- [~] Tích hợp tối ưu/QA: worker+snapshot/generation, reset ngữ cảnh khi đổi field/con trỏ/ngôn ngữ/undo, ranking bounded không quét history trên UI, DataStore writer coalesce; native Redmi dữ liệu lumina tổng hợp đã học→lưu qua mở lại→gợi ý→clear0từ, restoredOFF; batch IO250ms/32events và boundedchannel128, flow decode Default, epoch stale tests đạt. Chưa baseline/profile jank với model lớn, chưa corpus quality/human accuracy.

### Nhánh tùy biến `feature/flick-predictions`

- [x] Gợi ý trên phím chữ và vuốt lên để chèn từ tiếng Việt kèm dấu cách. Hỗ trợ Telex/VNI, công tắc riêng mặc định tắt, dự đoán ngoại tuyến theo từ đứng trước, ưu tiên tần suất cá nhân khi người dùng bật học.
- [x] Kiểm thử gõ thường, vuốt xuống ký hiệu, từ gợi ý đổi trong lúc vuốt và trường riêng tư. Kiểm thử trên Android Emulator với thao tác vuốt vào trình soạn thảo Android, cả sau dấu cách lẫn khi đang gõ tiền tố.
- [ ] Đo hiệu ứng trên điện thoại thật và so sánh độ chính xác với Laban Key trên cùng bộ câu chưa dùng để biên soạn dữ liệu.

## Tùy chỉnh kích thước — user yêu cầu làm kỹ sau bộ gõ/gợi ý
116tests/build/lint release đạt. Mới kiểm tra tự động dọc/ngang min/max/một tay/giới hạn parent/persistence, native còn ở gói tích hợp.
- [x] Tách chiều cao dọc/ngang, kích thước/độ thoáng mặt phím và cỡ chữ; UI live preview/reset, lưu DataStore và áp dụng ngay không đổi nhầm hitbox/phím đặc biệt.
- [~] Kiểm tra min/max trên điện thoại nhỏ/lớn, dọc/ngang/một tay, fontScale lớn và insets/camera/caption: không chồng phím, không che editor, không mất globe/mic/ABC/Return. Nativegraphics unit min/max/dọc-ngang/một tay/parentheight/persistence đạt, Redmi nút tăng→103%/105%/105%/7 rồi giảm về100/100/100/6 và preview đã kiểm. Còn nhiều kích thước/máy và fontScale thực.

## Dịch ngay trên bàn phím — user yêu cầu làm lần lượt
User đã chê bố cục0.5.0 cồng kềnh:0.5.1 thay thành toolbar40dp+source44dp; chỉ thêmpreview28dp khi cókếtquả, gomChèn/Tải/Hủy trênthanh, bỏstriptrống/footercompact. Đã có ảnh nativefinal dọc/ngang/sáng/tối và cài-r cùng khóa release, APK máy khớp SHA.
- [x] Engine dịch trên máy có model tải theo lựa chọn rõ ràng, chọn nguồn/đích và đảo chiều, trạng thái tải/lỗi/hủy, không upload câu/nét viết/audio và không lưu lịch sử dịch; đối chiếu ML Kit Translation/terms hiện hành trước triển khai.
- [x] Panel dịch với ô nguồn riêng, xem bản dịch/chèn/ABC, dùng bộ gõ Luma và không nhập query nguồn vào editor ngoài; giữ focus/generation khi đổi app/field/ngôn ngữ, bỏ qua trường nhạy cảm, dọc/ngang/theme/insets tốt. Việt↔Anh model download explicit/swap/Insert/offline đã chạy Redmi0.5.0;0.5.1 compact2hàng+preview28dp/clear/Chèn/native nguồn không vào host, dọc-ngang/sáng-tối đã kiểm.120tests/build/lint0lỗi17cảnhbáo đạt. Không lưu draft khi app tạo ô nhập mới lúc xoay; các cặp ngoàiVI/EN chưa nghiệm thu máy.

- [x] Theo yêu cầu mới: nhãn phím cách theo ngôn ngữ (Việt/Anh/Trung/Nhật/Nga và toàn catalog), giữ tìm emoji riêng, 120tests/build/lint và native Việt/Anh trong bảng dịch đã đạt; mapping toàncatalog được unit kiểm tra. Không đổi Enter/space behavior.

## Cập nhật theo yêu cầu sau0.5.1
- [x] Cài cùng APK0.5.1 release lên OPPO bằng install-r; xác minh version/chữ ký/SHA và giữ dữ liệu, không dùng debug/uninstall/UTP hoặc đụng SMS. Đã cài thành công, version14/0.5.1/non-debug/SHA APK khớp, firstInstallTime giữ nguyên, Luma mặc định và Settings mở được; không nghiệm thu lại toàn bộ tính năng/SMS trên OPPO.
- [~] Rà soát thay đổi0.4.2–0.5.1, kiểm tra source/secrets/giấy phép/build/test/lint, commit và push source lên main theo yêu cầu mới; không tạo tag/GitHub Release hoặc upload APK.
