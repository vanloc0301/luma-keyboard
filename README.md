# Luma Keyboard

Bàn phím Android cá nhân lấy cảm hứng từ trải nghiệm iPhone, triển khai bằng Kotlin, Custom View cho IME và Compose cho cài đặt. Không sử dụng mã nguồn, font hoặc hình emoji độc quyền của Apple.

Phiên bản mã nguồn: **0.6.1** (gõ không gạch chân, Telex trong thanh địa chỉ trình duyệt và ô raw, giao diện kiểu iOS 26 có nền kính, trackpad phím cách, thanh công cụ gói gọn, dịch kiểu Gboard có tùy chọn trực tuyến; đã cài release trên Redmi). GitHub Releases vẫn giữ APK0.4.1 theo yêu cầu; lần cập nhật này chỉ đẩy source, không tạo Release mới. Chưa tương đương toàn bộ tính năng hoặc chất lượng Gboard/iOS.

## Tải bản cài

[**Tải Luma0.4.1 APK release đã ký**](https://github.com/daitn02/luma-keyboard/releases/tag/v0.4.1) · Android8.0+64-bit ARM/x86_64. Mở mục Assets và chọn file `.apk`; file `.sha256` dùng kiểm tra tính toàn vẹn.

## Chức năng đã triển khai

- Gõ tiếng Việt Telex/VNI; mở lại từ đã chốt để đổi dấu sau khi xóa dấu cách hoặc đặt lại con trỏ.
- Vùng chạm thông minh kết hợp vị trí chạm và xác suất ký tự kế tiếp, độc lập gợi ý từ, giữ tâm phím và bỏ qua trường nhạy cảm.
- 19 phương thức nhập: Việt, Anh, Trung Pinyin, Nhật Romaji→Kana, Nga và các bố cục Latin khác. Viết tay chữ Hán bằng ML Kit chỉ xuất hiện với tiếng Trung.
- Gõ bằng cách vuốt trên8 corpus, gợi ý/tự sửa từ ngoại tuyến, từ điển cá nhân và phím tắt.
- Sáng/tối theo máy, bố cục ngang hết chiều rộng trên điện thoại Android11+, cỡ phím/font, phím số/ký hiệu, một tay, âm/rung.
- Emoji Unicode10 nhóm, thanh danh mục cuộn ngang, gần đây và tìm Việt/Anh.
- Clipboard opt-in: text/ảnh, ghim/xóa, mục thường hết hạn sau1 giờ. Dán ảnh phụ thuộc app nhận.
- Giọng nói ngoại tuyến: tiếng Việt VietASR/Sherpa-ONNX/Silero VAD có sẵn;12 model Vosk khác tải theo lựa chọn riêng.

Chưa có sticker/GIF trực tuyến, bộ chuyển Kana→Kanji, skin-tone picker riêng hoặc mô hình dự đoán câu như Gboard. Chính tả/ngữ pháp hiện ở mức cơ bản. Xem [ROADMAP](docs/ROADMAP.md).

## Build

Yêu cầu JDK17, Android SDK35, NDK27.0.12077973 và CMake3.22.1. Gradle8.11.1, AGP8.7.3, Kotlin2.1.21 và Compose1.8.2; không dùng Material UI.

Clone repository rồi mở bằng Android Studio. Đặt SDK của bạn trong `local.properties` (không commit), ví dụ `sdk.dir=C:/Android/Sdk`.

Windows:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:assembleRelease :app:testReleaseUnitTest :app:lintRelease
```

macOS/Linux:

```sh
chmod +x gradlew
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
./gradlew :app:assembleRelease :app:testReleaseUnitTest :app:lintRelease
```

APK debug: `app/build/outputs/apk/debug/`. Gradle tạo APK release **chưa ký** tại `app/build/outputs/apk/release/`; dùng khóa riêng của bạn để ký bản tự build. Private key của bản cá nhân không công khai. Không dùng khóa khác cài đè lên bản đang dùng hoặc tự gỡ app để xử lý lỗi chữ ký.

Repository có mã Kotlin/C++, resources, tests, từ điển, model Việt và AAR Sherpa cần cho bản hiện tại. Model/AAR khoảng94 MiB; lần build đầu cần mạng tải Gradle, Android SDK và dependency Maven. Snapshot này không cần Git LFS.

## Kiểm thử

Bản0.4.1 đạt99 bài `testReleaseUnitTest`, `assembleRelease`, `lintRelease` với0 lỗi/13 cảnh báo. Đã chạy10 kiểm tra gõ/UI và3 kiểm tra/quan sát voice trên release trong màn Gõ thử sản phẩm. Không suy ra mọi app/máy đều ổn định hoặc độ chính xác ngang iPhone. [Phạm vi kiểm chứng](docs/VALIDATION.md).

Script ADB cần `--serial <serial>`, dùng dữ liệu tổng hợp; một số script hình học dành riêng OPPO/Redmi được ghi trong docstring. Không dùng UTP/`connectedDebugAndroidTest` trên điện thoại cá nhân: cleanup có thể gỡ ứng dụng khi cài test APK thất bại. Ưu tiên máy thử nghiệm và đọc script trước khi chạy.

## Dữ liệu và quyền riêng tư

Không log nội dung gõ/nét viết/audio; không học mật khẩu hoặc lịch sử gõ. Từ điển chỉ lưu mục tự thêm. Clipboard chỉ lưu khi bật, bỏ sensitive/password/incognito; mục không ghim TTL1 giờ. Micro chỉ mở sau quyền Android và thao tác Bắt đầu nghe, không tự bật khi mở bảng voice.

Không gửi văn bản/nét viết/âm thanh lên dịch vụ nhận dạng. Internet phục vụ model Vosk do người dùng chọn và ML Kit tải/cập nhật model. ML Kit gửi metrics SDK theo điều khoản Google, đã công bố trong app. Không có Accessibility service.

Khóa ký, password/DPAPI, cấu hình SDK cá nhân, ảnh đính kèm, log kiểm thử máy riêng và thư mục build không thuộc repository công khai.

## Thành phần bên thứ ba và giấy phép

Xem [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES.md), [docs/licenses](docs/licenses) và [notices đóng gói](app/src/main/assets/licenses). Giữ attribution khi phân phối lại dữ liệu/thành phần bên thứ ba.

Mã ứng dụng do dự án viết chưa được chọn giấy phép mã nguồn mở chung; công khai repository không thay thế điều khoản từng thành phần bên thứ ba.

## Thiết kế

[Kiến trúc](docs/systems/architecture.md) · [Chạm thông minh/sửa dấu](docs/systems/smart-touch.md) · [Nhập liệu nâng cao](docs/systems/advanced-input.md) · [Tham khảo giao diện](docs/systems/ios-reference.md)

## Dịch và cá nhân hóa
Trên nhánh iBBKey, bản dịch được xem trực tiếp ở bảng Dịch và chỉ đi vào ô nhập sau khi bấm **Chèn**. Bộ chọn nhớ cặp ngôn ngữ và danh sách gần đây, đồng thời đánh dấu gói có thể dùng ngoại tuyến.

Dịch trong IME dùng [Google Translate](https://translate.google.com) qua [ML Kit on-device Translation](https://developers.google.com/ml-kit/language/translation). Tải gói theo thao tác rõ ràng (~30MB/ngôn ngữ), sau đó xử lý trên máy, không gửi câu nguồn/kết quả lên máy chủ hoặc lưu lịch sử. SDK gửi metrics và có thể cập nhật model theo [điều khoản ML Kit](https://developers.google.com/ml-kit/terms). Attribution chính thức từ bộ badge Google, giữ nguyên bitmap, chỉ dùng cạnh kết quả dịch; tài sản không thuộc giấy phép mã nguồn Luma. Bản dịch phù hợp giao tiếp thông thường, cần xem lại trước khi chèn.

Học từ/cặp từ opt-in, chỉ lưu đếm có giới hạn trên máy và có xóa; không câu thô/app/người nhận, không password/incognito/email/URL/NO_SUGGESTIONS/số/paste/voice. Không có federated upload. Chiều cao dọc-ngang riêng, mặt phím/khe hàng/cỡ chữ, xem trước và reset. Phím cách dùng nhãn theo ngôn ngữ.

Các script kiểm thử `scripts/redmi-*.py` yêu cầu `--serial <serial>` và nhận `--adb <đường-dẫn-adb>` (mặc định dùng `adb` trên PATH). Ví dụ: `python scripts/redmi-smoke.py --serial <serial> --adb C:/DevTools/android-sdk/platform-tools/adb.exe`. Đây là helper lịch sử cho debug fixture, không dùng để thay bản release trên điện thoại cá nhân.
