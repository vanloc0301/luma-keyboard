# Dịch trong IME

## Cấu hình iBBKey trên nền Luma 0.6.1

- Mặc định dùng ML Kit 17.0.3 và chỉ tải gói khi người dùng chọn. **Cài đặt → Dịch** có tùy chọn Google Cloud Translation v2 hoặc Microsoft Translator v3 dùng API key do người dùng nhập. Mã vùng Azure áp dụng cho tài nguyên theo vùng hoặc đa dịch vụ.
- `OnlineTranslationSettings` giữ công tắc mặc định tắt, lựa chọn nhà cung cấp và key mã hóa AES-GCM bằng Android Keystore. `CloudTranslator` gửi JSON qua HTTPS tới endpoint cố định khi Android xác nhận Internet. Chỉ gửi bản nháp trong bảng Dịch, không lưu lịch sử hay nội dung lỗi từ máy chủ.
- `KeyboardTranslator` ưu tiên nhà cung cấp đã chọn và chuyển sang `LocalTranslationEngine` khi mất mạng, chưa có key hoặc dịch vụ lỗi. Nếu thiếu gói ML Kit, người dùng chọn **Tải gói**. Danh sách ngôn ngữ cho phép tải trước gói của cặp hiện tại kể cả khi dịch trực tuyến đang hoạt động. Xác thực/hạn mức tạm ngừng gọi cloud trong phiên để tránh lặp yêu cầu. Nhãn nguồn theo kết quả thực tế.
- Tích hợp tách câu/dòng và cache 128 đoạn trong bộ nhớ, xóa cache khi đóng bảng. Nguồn tối đa 2.000 ký tự, ô nguồn hiện tối đa ba dòng ở dọc hoặc hai dòng ở ngang. Nhớ cặp và ngôn ngữ gần đây, đánh dấu gói đã tải.
- Bản dịch hiện trong vùng xem trước và chỉ vào ô nhập khi bấm **Chèn**. Enter có thể yêu cầu dịch lại khi chưa có bản dịch. Dùng kiểm tra phiên ô nhập và phiên bản bản nháp để loại phản hồi cũ. Nếu ứng dụng không nhận văn bản, bản nháp và kết quả giữ lại để thử lại.

## Lịch sử upstream 0.6 (kiểu Gboard)

- Engine lai: `CloudTranslationEngine` (Cloud Translation v2, key user nhập ở Cài đặt › Dịch, công tắc mặc định tắt, cần mạng VALIDATED) → fallback `LocalTranslationEngine` (ML Kit). Lỗi 400/401/403/429/timeout/mất mạng hiện trạng thái màu cam và dịch offline nếu có gói. Nguồn "Tự nhận diện" chỉ khi online sẵn sàng; offline đoán theo chữ viết (`TranslationLanguages.guess`).
- Offline: `SentenceSplitter` tách câu/dòng, giữ khoảng trắng; cache LRU 128 câu. Giới hạn nguồn 2000 ký tự. Debounce 280ms.
- Host: bản dịch là composing text trong ô của app (`session.offerWord`), tự thêm dấu cách nếu ký tự trước con trỏ không phải khoảng trắng. Xong/Return/‹/đổi field chốt (`finishComposingText`); X xóa cả nguồn lẫn composing; app tự chốt → `hostCommitted()` xóa nguồn.
- UI: toolbar 40dp (ngang 36) + nguồn 1–3 dòng (ngang 2) + dòng trạng thái 22dp chỉ khi có kết quả/lỗi; picker rộng toàn panel với Gần đây (4), nhãn "ngoại tuyến", nhớ cặp trong `TranslationSettings`.
- Tests: TranslationTest (splitter, live compose/Xong/X/hostCommitted/field cũ, online ưu tiên + fallback 403/mất mạng). Native Redmi 0.6.0 offline: Tôi yêu em→I love you, good morning/how are you→Chào buổi sáng bạn thế nào, picker, đảo, settings. Online thật chưa chạy (chờ key).


Google ML Kit on-device Translation17.0.3; danh sách ngôn ngữ từ TranslateLanguage, >=50. Model tải explicit qua Wi-Fi/current; ~30MB/ngôn ngữ, tiếng Anh pivot theo SDK. Không cloud fallback hoặc gửi text để dịch. SDK có modelupdates và metrics theo terms, công bố ở UI/privacy/README. Official attribution PNG giữ nguyên từ zip Google, chỉ dùng theo branding. (Phần dưới là ghi chú 0.5 lịch sử.)

KeyboardTranslator giữ EditableInputConnection và InputSession riêng; mọi phím/emoji/cursor/glide/CJK đi vào nguồn nội bộ, chỉ Insert/Return với kết quả đúng token+field mới chèn host. Callback model/translate có cancellation/version/field guards; editor generation mới đóng/wipe draft. Không lưu lịch sử hoặc học từ bảng dịch. Model tải SDK không cung cấp cancel thực; Hủy chờ bỏ kết quả và nói rõ task có thể tiếp tục. Timeout/error có trạng thái thử lại; client close khi rời panel. Pinyin dùng cùng worker/decoder với IME, không mở nativeglobal decoder ở hai thread.

Nguồn và kết quả tối đa1000 ký tự đầu vào, auto debounce450ms; source/target selector/swap/ABC, bản dịch preview trước Insert. Source/target hiện mặc định theo keyboard khi mở, chưa nhớ cặp sau đóng; không giữ draft qua việc app tạo lại ô nhập khi xoay để tránh chèn nhầm field. Layout0.5.1 hai hàng toolbar40dp (ngang36dp)+source44dp, chỉthêmpreview28dp khi có kết quả/notice; Chèn/Tải/Hủy trên toolbar, sourceXclear, chạm previewmở đầyđủkèm badge. BỏstriptrốngLatin, footer42dpportrait; IME vẫn giữ navigation/caption và giới hạn chiều cao.

Tests: TranslationDraft stale text/pair/field/close; catalog/space labels; realEditText Telex nguồn riêng với fakeengine, chèn explicit/một lần/fieldguard. Native Redmi0.5: Tôi yêu em→I love you; đảo I love you→Tôi yêu bạn; host chỉ nhận sau Chèn, nguồnclear; tắt WiFi (mobilecũ0) hello→xin chào đạt và WiFi1đãrestore. Các case dịch/swap/offline ban đầu ở0.5.0 (backendkhôngđổi); final0.5.1 source khôngleak/chèn đúng và compactdọc-ngang/sáng-tối đã chạy máy.120unit/build/lint đạt0lỗi17cảnhbáo, kýreleasecũ, SHAAPKmáykhớp.

Nguồn API/terms/brand đã đọc2026-12-05:
- https://developers.google.com/ml-kit/language/translation/android
- https://developers.google.com/ml-kit/language/translation
- https://developers.google.com/ml-kit/language/translation/translation-language-support
- https://developers.google.com/ml-kit/terms
- https://developers.google.com/ml-kit/language/translation/translation-terms
- https://docs.cloud.google.com/translate/attribution
- https://docs.cloud.google.com/static/translate/images/google-translate-attribution.zip
