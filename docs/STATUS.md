# Luma0.5.1/code14 — đã cài release trên Redmi và OPPO
Ngày2026-12-05. User vừa yêu cầu cài OPPO và đẩy source GitHub, không tạo Release. OPPO đã cài xong, source đang rà soát trước commit/push; latest binary vẫn v0.4.1.

## Nhánh tùy biến vuốt lên / 2026-12-06

- Fork `vanloc0301/luma-keyboard` lấy mã nguồn 0.5.1 tại `87211ca`. Nhánh `main` cục bộ theo `upstream/main`. Thay đổi nằm trong working tree của `feature/flick-predictions`. Khi đã lưu thay đổi vào commit trên nhánh này, lấy cập nhật bằng `git fetch upstream` rồi `git merge upstream/main`.
- Bật trong **Chỉnh sửa và đề xuất → Vuốt lên để nhập từ** với **Đề xuất từ** đang bật. Nhãn gợi ý nằm trên phím chữ. Khi vuốt, nhãn theo chuyển động dọc rồi mờ dần lúc chèn. Dự đoán dùng từ điển và 169 mục ngữ cảnh biên soạn cục bộ, kèm thống kê cá nhân nếu đã bật học. Tính năng bỏ qua các trường mật khẩu, email, URL, chế độ riêng tư và trường yêu cầu tắt gợi ý.
- Build APK debug, 123 kiểm thử JVM, lint 0 lỗi và hai kiểm thử trên Android Emulator. Đã xác nhận vuốt tiếp từ sau dấu cách, thay tiền tố đang gõ và Telex thông thường. Chưa có số liệu độ mượt trên điện thoại thật hay so sánh độ chính xác trực tiếp với Laban Key.

## Giai đoạn hiện tại / Đã làm
- User yêu cầu lần lượt bộ gõ→học/gợiý→kích thước→dịch; sau đó chê bố cục dịch lớn và yêu cầu Space theo ngôn ngữ. Đã triển khai, build/test và cài Redmi.
- Telex/VNI chuyển â↔ă/ô↔ơ/ư/ươ/d→đ trễ,6tones/case/restore/undo/escape; laamsw→lắm, yeue/yeeu→yêu, lội kéo dài không chạy dấu. Native19/19 ở0.5.0, engine không đổi0.5.1.
- OPPO SMS metadata0xac041/0x44000004: bỏ cấm compose SHORT_MESSAGE; NO_SUGGESTIONS vẫn tắt trợ giúp/học.106unit checkpoint policy; user bảo để họ thử SMS sau, không chạm draft. OPPO nay đã cậpnhật0.5.1, chưa test lại SMS theo thỏa thuận.
- Học opt-in defaultOFF, counts2000từ/4000cặp có giới hạn; Space→từ sau xác nhận, undo/cursor/field/paste/voice reset, epoch chặn stale sau disable/clear. IO batch250ms/32events/channel128; decodeflowDefault, rankingworker. Không câu thô/app/người nhận/server. Chỉ ngôn ngữ có corpus/glideTag (8nhóm), không CJK. Native lumina3lần→1từ→qua mở lạiapp→gợiýLumina→clear0từ, restoredOFF. Từ điển tay độc lập.
- Gợi ý accentfold prefix/case dedup/tần suất/ngữ cảnh, giữ từđang gõ và correction bảo thủ. Không phải model ngôn ngữ/humanqualityGboard; chưa benchmarkhistory lớn.
- Size: dọc42–76/ngang28–48 riêng; mặt phím70–115/khe dọc2–12/font riêng; preview/reset, clamp màn/parent để giữ footer. Unit nativegraphics min/max/onehand/limits/persistence; Redmi4nút tăng→103/105/105/7 rồi giảm100/100/100/6, preview đãxem. Chưa fullma trận máy/fontScale.
- Dịch MLKit17.0.3 >=50ngôn ngữ, downloadmodel explicit WiFi/current, localtext/nohistory/SDKmetricsdisclosed/officialbadge. SeparateEditableInputConnection/InputSession, CJK/glide riêng không rò host, token+fieldguard, modelSDK không cancel tải thật (UI Hủy chờ nói rõ), timeout/retry/close.
-0.5.1 theo phản hồi: toolbar40dp(ngang36)+source44dp, preview28dp chỉ khi cần, Chèn/Tải/Hủy trên thanh, Xclear và preview mở rộng; bỏ stripLatin trống/footer42portrait. Mainkeyboard không đổi. Space nhãn toàncatalog Việt/Anh/Trung/Nhật/Nga…, emoji search nhãn riêng.

## Kiểm chứng / APK
-120/120 testReleaseUnitTest; assembleRelease/lintRelease đạt0lỗi17cảnhbáo. git diff --check đạt. Không benchmarkjank/voice mới; user đã ưngvoice, engine giữnguyên.
- Native0.5.0: Tôi yêu em→I love you, đảo→Tôi yêu bạn, Insert mới vào host, nguồnclear. ModelVItải explicit; WiFiOFF/mobile0 hello→xin chào đạt, đãrestoreWiFi1/mobile0.
- Final0.5.1: compact dọc/ngang/sáng/tối, Chào bạn→Hello, Tôi yêu em→I love you, sourcekhôngvàohost và Insertchènđúng. Ảnh outputs/Luma-0.5.1-dich-gon.png, -ngang.png, -toi.png. Lầnđầuharness tap quá sớm chưa mởpanel nên chỉgõ vào Gõthử tổnghợp; đã sửa timing/geometry và testlại, không liên quanSMS/appprivate.
- outputs/LumaKeyboard-0.5.1-release.apk +.apk.sha256; SHA5a9214144b71ac4a92d72350256df48ddbd102f9c13c24333fcf6edaadef960a. Đãkýcùngcert/install-r Redmi, APKmáykhớpSHA, flags khôngDEBUGGABLE, firstInstallTimegiữnguyên11:21:56. Chỉreleasekhônguninstall/UTP/mic/SMS.
- Reports ignored docs/qa/release-0.5.1-contract.json, release-0.5.0-native.json, redmi-telex-0.5.0-results.json; helperswork/qa-050.py (productguard +bluegeometry), work/redmi-telex-050.py.

## Đang dở / Bước tiếp theo
- Chờ user thử OPPO stockSMS theo thỏa thuận; OPPO đã cài0.5.1cùngkey; nếu test tiếp chỉ dùng draftmới rỗng khôngngườinhận. Không đụng draft cũ.
- ROADMAP mục QA học/size còn profile model lớn, corpus/human accuracy, nhiều app/máy/fontScale/TalkBack. Dịch mới thựcnghiệmVI/EN; các cặp khácchưa native. Không nhớcặp sauclose; apprecreatefield lúcxoay sẽxóadraft đểtránh chènnhầm.
- User chê layout0.5.0, ưu tiên nhìnảnh0.5.1/feedback hiện tại, không quay về layoutlớn cũ. Sourcephầnchính app/src/main/java/dev/luma/keyboard/translation/{KeyboardTranslator,TranslationEngine,TranslationPanel}.kt, engine/TypingMemory.kt, settings/LearningStore.kt.

## Lưu ý / Git và thiết bị
- Redmi Turbo4Pro vừa kết nối (adb devices lấyserial), đã0.5.1 vàdefaultIME Luma. ĐãrestorethemeSYSTEM, rotationfree, WiFi1/mobile0/stay_on0; họcOFF/0từ và size100/100/100/6 nhưcũ. Kết thúc ởSettingsroot, không giữdraftdịch. Khôngagentđượcgiao lượt này.
- Khóa .signing/luma-personal-release.p12 +password.dpapi gitignored/DPAPIcurrentWindows; không tạo lại/đưa Git/APK/sourcezip. Cert docs/release-signing-certificate.json SHA5a190eaa03bf8369d22449b47c01879d23764bf445da338a8148e0d6c403f9e8. sign scripts/sign-personal-release.ps1, install --no-streaming -r.
- Build .\gradlew.bat :app:assembleRelease :app:testReleaseUnitTest :app:lintRelease; JDK17/SDK35 C:/DevTools/android-sdk. MergeDex đôi khi bị Windows lock file, rerun đạt; không recursive-delete. package-personal-release.py prosehardcode0.4.1 không chạy nguyêntrạng cho0.5.1.
- RepoPUBLIC https://github.com/daitn02/luma-keyboard; latest https://github.com/daitn02/luma-keyboard/releases/tag/v0.4.1. User đã cho phép commit/push source0.4.2→0.5.1 trong lượt này; không tạo tag/Release/upload APK. Audit đã tìm và sửa7helper Redmi cũ ghi cứng serial thành --serial/--adb (mock CLI routing đạt); không viết lại lịch sử Git. Keys/work/outputs/qa/attachments bịignore. Không tuyênbốfullGboard/iOS hoặc khôngbugs.

OPPOinstallQA:0.5.1/code14/non-debug, SHA khớp cùng APK Redmi, firstInstallTime giữ nguyên, defaultIME Luma và mở Settings đạt. Reportignored docs/qa/oppo-0.5.1-install.json. Chỉ nghiệm thu cài/nâng cấp/khởi động, không mic/SMS hoặc benchmark mới.
