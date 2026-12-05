# Luma 0.6.1/code16 — gõ không gạch chân, gõ Việt trong trình duyệt, thanh công cụ trên; đã cài Redmi
Ngày 2026-12-06. Đã commit 25f6a40 và push main lên GitHub (gồm 0.6.0–0.6.1); không tạo tag/Release, Release vẫn 0.4.1. APK outputs/LumaKeyboard-0.6.1-release.apk SHA c34035ff884fc9cfd7f4874e69d3fabf04065c6595d77085e716133727da5538, ký khóa release, install -r Redmi.

## iBBKey · Từ kế tiếp và Graphite 2,5%

- Hàng cuối Graphite cao hơn hàng chữ 2,5% theo chiều cao hiện hành, thay mức 4% trước đó.
- Dự đoán tính từ ngữ cảnh đã kiểm tra ngay khi chèn kết quả vuốt. Hai ký tự đầu của từ kế tiếp được xử lý không qua khoảng chờ gộp phím, tăng trọng số ngữ cảnh trên các ứng viên khớp tiền tố. Gợi ý cùng chữ đầu đủ liên quan có thể dùng chữ kế tiếp để cùng xuất hiện. Giữ vị trí vuốt đổi biến thể.
- Bổ sung 34 ngữ cảnh hội thoại tiếng Việt và 10 ngữ cảnh tiếng Anh. Tăng một phần điểm cho cặp từ đã gõ một lần, giữ ưu tiên cao cho cặp lặp và ngữ cảnh nhiều từ.
- APK `outputs/iBBKey-0.6.1-tu-ke-tiep-debug.apk` đã xác minh chữ ký debug. Build và 174 kiểm thử JVM đạt, 1 benchmark bỏ qua, lint 0 lỗi. Android Emulator xác nhận vuốt `gặp` sau `hẹn`, nhìn thấy `lại` và `nhau`, rồi lọc bằng `n` hoặc `nh` và vuốt chèn `nhau`. Đã thử lại vuốt từ và cụm Việt/Anh. Ảnh Graphite tại `outputs/ibbkey-graphite-25.png`. Chưa kiểm tra trên điện thoại thật.

## iBBKey · Gợi ý theo ngữ cảnh, email và Graphite

- Xếp hạng theo tần suất người dùng, cặp từ và thống kê nối tiếp theo khóa băm của 2–3 từ trước. Ưu tiên cụm từng gõ, giảm gợi ý chung và bỏ từ vừa nhập khỏi các đề xuất kế tiếp. Dữ liệu từ/cặp cũ được đọc bình thường.
- Gợi ý tên miền sau `@` và địa chỉ hoàn chỉnh in đậm khi có tiền tố khớp và đã được tự gõ ít nhất hai lần. Bộ nhớ email riêng lưu tối đa 32 địa chỉ cục bộ, dùng công tắc trong **Chỉnh sửa và đề xuất**. Tắt công tắc email xóa các địa chỉ đã nhớ. Kiểm tra tiền tố và phần sau con trỏ trước khi chèn.
- Hoàn tác/Làm lại bắt đầu ở trạng thái mờ và cập nhật theo thao tác sửa của trình soạn thảo. Graphite dùng cùng đường kẻ kim loại ở bảng số, ký hiệu và bàn phím số.
- APK `outputs/iBBKey-0.6.1-goi-y-email-debug.apk` đã xác minh chữ ký debug. Build đạt, 174 kiểm thử JVM đạt, 1 benchmark bỏ qua theo mặc định, lint 0 lỗi và 49 cảnh báo. Android Emulator API 36 kiểm tra lưu ngữ cảnh qua hai lượt gõ và chèn `ghé quán bánh cuốn`, tự gõ lại `xa`, hoàn thành Gmail/Outlook, học email và trạng thái Hoàn tác/Làm lại trong EditText. Ảnh bảng số/ký hiệu Graphite ở thư mục `outputs`. Chưa nghiệm thu trên điện thoại thật.

## iBBKey · Dịch trực tuyến, thanh địa chỉ và học từ

- Cài đặt Dịch có Google Cloud Translation v2 và Microsoft Translator v3. Dịch trực tuyến mặc định tắt. Nhập và lưu API key bằng Android Keystore. Khi mất mạng hoặc dịch vụ từ chối, dùng gói ML Kit đã tải. Chỉ nút **Chèn** ghi bản xem trước vào ứng dụng đích. Ghi nguồn Google cho kết quả Google Cloud/ML Kit, riêng Microsoft có nhãn của Microsoft.
- Ô địa chỉ thường hỗ trợ toolbar và vuốt từ điển chung. Gõ Telex trực tiếp, vẫn kiểm tra nội dung trước khi sửa dấu và giữ URL khi gõ tên miền/đường dẫn. Ô riêng tư không xem gợi ý; mọi ô URL không dùng dữ liệu học. Bỏ vùng công cụ phụ dưới phím khi đã hiện toolbar; thu vùng đổi ngôn ngữ khi tắt toolbar.
- Graphite giữ hàng Space/Enter cao hơn hàng chữ 4% ở mọi mức chỉnh. Shift có nền và vạch lam rõ hơn. Gợi ý hàng trên giữ đủ chữ trong lúc vuốt và có nhịp bay riêng trước khi mờ. Clipboard theo công tắc lịch sử; Dịch có công tắc hiển thị riêng.
- Telex là lựa chọn hoạt động mặc định và subtype mặc định của Android khi chưa chọn riêng. `IBBKeyFeatures` tắt vuốt từ qua nhiều phím tại điểm vào bàn phím; giữ engine và định dạng cài đặt Luma để hợp nhất sau này.
- Học chữ người dùng tự chốt, ưu tiên chính tả từng nhập và ghi nhận hoàn tác tự sửa. Gợi ý học từ/cặp từ cục bộ, dùng cặp lặp và ngữ cảnh để mở rộng cụm. Vuốt lại trên cùng phím đổi biến thể có kiểm tra từ vừa chèn và văn bản ngay trước con trỏ. Chỉ giữ biến thể cuối để học khi người dùng xác nhận tiếp tục.
- APK `outputs/iBBKey-0.6.1-dich-va-goi-y-debug.apk`. Build debug và lint đạt, 172 kiểm thử JVM đạt, một benchmark bỏ qua theo mặc định, lint 0 lỗi và 49 cảnh báo. Emulator API 36 chạy bộ IME và kiểm tra lại trên hồ sơ trống việc đổi biến thể, học `xa`, học và vuốt cụm `ghé quán bánh cuốn`, Telex và mã hóa khóa hai nhà cung cấp. Thử trên Chrome thật của emulator, thấy toolbar và gợi ý, gõ `tieengs → tiếng` không có gạch chân và vuốt `xa → xã`. Chưa kiểm tra trên Bare, Brave hoặc điện thoại thật. Gọi dịch trực tuyến thật cần key hợp lệ.

## Tích hợp Luma 0.6.1 vào iBBKey

- Hợp nhất `25f6a40` và `b8abbaf`. Giữ iBBKey Graphite, vuốt từ, thanh công cụ riêng và học cục bộ. Thêm gõ trực tiếp có kiểm tra nội dung, Telex trong ô địa chỉ, trackpad và vùng chạm mới của Luma; phần bo phím/giao diện mới chỉ áp dụng ở chủ đề ngoài Graphite.
- Dịch trên máy giữ bước **Chèn** của iBBKey. Tích hợp bộ chia câu và cache trong phiên, ô nguồn nhiều dòng, danh sách gần đây, nhớ cặp đã chọn và nhãn gói ngoại tuyến. Mã upstream dùng Cloud Translation v2 khi người dùng cấu hình key; nhánh iBBKey dùng ML Kit cho dịch văn bản.
- Kiểm chứng bản hợp nhất bằng APK debug 0.6.1: JVM 167 đạt và một benchmark nghiên cứu bỏ qua theo mặc định, lint 0 lỗi (41 cảnh báo), Android Emulator API 36 đạt 7 bài IME. Thử bổ sung ô địa chỉ nhận `tieengs → tiếng`, dịch Việt→Anh bằng model ML Kit rồi đảo chiều khi tắt mạng và chèn `chào buổi sáng` vào ô đích. Chưa cài hoặc thử trên điện thoại thật.

## Tính năng upstream 0.6.1
- Gõ không composing (directWrite + rewriteBefore), ô raw TYPE_NULL gõ Telex bằng key event (phiên underline-fix). Native Gõ thử: không gạch chân.
- Trình duyệt: thanh địa chỉ báo inputType 0x80011/imeOptions 0x12000002 (Brave, Chrome). `EditorPolicy.vietnameseInUrl`, `InputSession.urlLiteral` (tên miền/đường dẫn giữ nguyên), `restoreForeign` + `VietnameseSpelling` (từ không phải âm tiết Việt về phím gốc khi cách/dấu URL — hiện CHỈ ô URL), bỏ qua inline autocomplete. Native Brave + Chrome: chào bạn, người việt, google, facebook đều đúng.
- Thanh trên: Dịch/Clipboard/Voice/Viết tay thành nhóm icon cố định mép phải thanh gợi ý (42dp/nút); quả cầu ở dưới (dọc góc trái, ngang đầu hàng dưới). Bỏ chữ "Telex" trên thanh.
- Chạm phím thông minh kiểu iOS (phiên underline-fix, docs/systems/smart-touch.md) — chưa thử tay.
- Cài đặt: "Tự động viết hoa đầu câu" (đã có, đổi tên cho rõ), "Rung khi gõ"/"Cường độ rung" thay "Cảm ứng".
- 152/152 unit, assembleRelease + lintRelease 0 lỗi.

## Nhánh tùy biến vuốt lên / 2026-12-06

### Dịch trực tiếp trong bảng bàn phím

- Lấy luồng chọn nguồn/đích và chèn văn bản từ tài liệu Samsung làm tham chiếu. iBBKey dùng ô gõ riêng, nút đảo chiều và bản xem trước tự cập nhật sau 350 ms. Bản xem trước tối đa hai dòng ở chế độ dọc và có thể chạm để mở đầy đủ. Chèn chỉ ghi bản dịch hiện tại, đồng thời giữ bản nháp nếu ứng dụng đích từ chối ghi.
- Giữ Google ML Kit và tải gói theo yêu cầu như upstream. Văn bản không rời thiết bị và chỉ tải gói khi người dùng chọn. Đảo chiều sử dụng bản dịch có sẵn làm nguồn khi phù hợp và đổi bố cục gõ nếu được hỗ trợ. Không lưu lịch sử dịch hoặc tự gửi tin nhắn.
- Android Emulator API 36 đã tải gói, hiển thị bản dịch trực tiếp Việt→Anh, đảo chiều, tắt Wi-Fi và dữ liệu, rồi dịch `good morning` thành `chào buổi sáng`. Ô đích giữ nguyên đến khi bấm **Chèn**, sau đó nhận đúng bản dịch. Ảnh ở `outputs/ibbkey-dich-truc-tiep.png`. Build APK debug, 135 kiểm thử JVM, 7 kiểm thử Android Emulator và lint 0 lỗi (47 cảnh báo). Chưa kiểm tra phiên bản này trên điện thoại thật hoặc benchmark chất lượng ngoài cặp Việt–Anh.

### Icon Xóa và Viết hoa cao hơn

- Tăng chiều cao phần hình của Xóa khoảng 16% và Viết hoa khoảng 16% trong Graphite, giữ chiều rộng và vùng chạm. Kiểm tra tỉ lệ bằng ảnh raster trong bộ JVM.
- Build APK debug đạt, 134 kiểm thử JVM và lint 0 lỗi (47 cảnh báo). Ảnh Android Emulator API 36 ở `outputs/ibbkey-graphite-icon-cao-hon.png`. Chưa kiểm tra trên điện thoại thật.

### Icon đặc của Graphite

- Xóa có thân trắng đặc và dấu X tối. Emoji có mặt tròn trắng với mắt, miệng tối. Enter dùng mũi tam giác và thân ngang mảnh liền nét. Dấu cách dùng một nét ngang dài với hai đầu vuông thấp. Thay đổi chỉ ở phần vẽ của Graphite.
- Build APK debug đạt, 134 kiểm thử JVM, 7 kiểm thử Android Emulator và lint 0 lỗi (47 cảnh báo). JVM kiểm tra phần tô của Xóa, dấu X, mặt cười và tỉ lệ Enter/Dấu cách. Đã xem ảnh Android Emulator API 36 tại `outputs/ibbkey-graphite-icon-trang.png`. Chưa kiểm tra trên điện thoại thật.

### Icon thấp, khe mỏng và cân lại chiều cao Graphite

- Vẽ lại Shift trắng đặc và thấp, Dấu cách nét thẳng, Enter thân ngang dài và Xóa viền thấp rộng. Mặt phím gần đen có viền chìm hơn, khe ngang mặc định hẹp hơn và vẫn giữ dải bạc giữa các hàng.
- Với kích thước dọc mặc định, trước khi áp dụng hệ số chiều rộng, hàng chữ khoảng 49 dp, hàng đáy khoảng 46 dp và thanh công cụ khoảng 36 dp. Chiều cao Graphite của hàng đáy tăng khoảng 4 dp so với lần trước.
- Build APK debug đạt, 134 kiểm thử JVM, 7 kiểm thử Android Emulator và lint 0 lỗi (47 cảnh báo). JVM kiểm tra tỉ lệ icon, phím Shift tô kín, chiều cao thanh công cụ và vùng chạm. Ảnh Android Emulator API 36 ở `outputs/ibbkey-graphite-khe-mong.png`. Chưa kiểm tra trên điện thoại thật.

### Hạ độ sáng mặt phím Graphite

- Hạ tông mặt phím về gần đen với chuyển sắc nhẹ, giảm độ sáng cạnh vát và giữ phản hồi sáng nhẹ khi nhấn. Kích thước phím và dải bạc giữa các hàng giữ từ bản trước.
- Build APK debug đạt, 134 kiểm thử JVM và lint 0 lỗi (47 cảnh báo). Ảnh đối chiếu Android Emulator API 36 ở `outputs/ibbkey-graphite-toi.png`. Chưa kiểm tra trên điện thoại thật.

### Graphite có mặt phím nổi và hàng đáy gọn

- Mặt phím có cạnh trên bắt sáng, nền xám chuyển sắc và chân phím tối. Khi nhấn, mặt phím hạ xuống gần chân. Graphite thu hàng chữ khoảng 7% và hàng đáy khoảng 22% so với cấu hình trước đó. Với mặc định dọc, hàng chữ và hàng đáy lần lượt khoảng 50 dp và 42 dp trước khi áp dụng hệ số theo chiều rộng màn hình. Kích thước trong Cài đặt vẫn điều chỉnh được.
- Build APK debug đạt, 134 kiểm thử JVM, 7 kiểm thử Android Emulator và lint 0 lỗi (47 cảnh báo). Kiểm tra chiều cao, vùng chạm Dấu cách/Enter và vuốt gợi ý. Ảnh Android Emulator API 36 ở `outputs/ibbkey-graphite-3d-gon.png`. Chưa kiểm tra trên điện thoại thật.

### Mặt phím Graphite có viền

- Mỗi phím Graphite có mặt xám than chuyển sắc nhẹ, viền mảnh và khe tối phân cách. Mặt phím sáng hơn khi nhấn. Giữ dải bạc giữa các hàng và kéo dài nét ngang của biểu tượng Dấu cách và Enter mà không đổi vùng chạm.
- Build APK debug đạt, 134 kiểm thử JVM, 7 kiểm thử Android Emulator và lint 0 lỗi (47 cảnh báo). Kiểm tra tương phản giữa mặt phím và khe, phản hồi nhấn, chiều dài icon và cử chỉ vuốt. Ảnh Android Emulator API 36 ở `outputs/ibbkey-graphite-vien-phim.png`. Chưa kiểm tra trên điện thoại thật.

### Dải kim loại và gợi ý hai tông

- Graphite dùng dải bạc hẹp có cạnh sáng và bóng dưới giữa các hàng phím. Font phím dùng sans-serif-medium của Android. Vẽ mới biểu tượng Dấu cách, Enter, Xóa và Emoji cho Graphite. Phím chuyển khỏi bảng chữ hiện `?123` trên cả Graphite và giao diện mặc định.
- Nhãn gợi ý phân biệt phần khớp chính xác với chữ đã gõ và phần còn lại. Chuẩn hóa Unicode trước khi so khớp dấu tiếng Việt. Khi vuốt, phần còn lại sáng dần và cả nhãn bay lên. Nếu hai gợi ý trùng phím tiếp theo, có thể đặt ứng viên sau trên một phím còn trống trong phần chưa gõ.
- Đã đối chiếu [video Z10](https://www.youtube.com/watch?v=sXaINzhzARQ), chụp giao diện đang gõ `See you th` trong `outputs/ibbkey-graphite-vien-kim-loai.png` và xác nhận vuốt chèn `See you there ` trên Android Emulator API 36. Build APK debug đạt, 134 kiểm thử JVM, 7 kiểm thử Android Emulator và lint 0 lỗi (47 cảnh báo). Chưa kiểm tra trên điện thoại thật.

### Graphite phẳng theo ảnh đối chiếu

- **Chủ đề → Graphite** chuyển sang nền gần đen liền, phím không có mặt nổi ở trạng thái nghỉ, vạch ngang mảnh và chữ phím in hoa. Nhãn gợi ý xám trung tính với viền tối mảnh. Bỏ gờ ánh kim, tông kem và màu nền riêng của Enter. Vùng chạm, quy tắc viết hoa, vị trí gợi ý và cử chỉ vuốt vẫn dùng luồng hiện hành.
- Build APK debug đạt, 133 kiểm thử JVM, 7 kiểm thử Android Emulator API 36 với Graphite và lint 0 lỗi (47 cảnh báo). Kiểm tra màu nền và phản hồi nhấn trong bài JVM, chọn Graphite bằng Cài đặt và chụp phần bàn phím ở `outputs/ibbkey-graphite-phang.png`. Chưa kiểm tra giao diện trên điện thoại thật.

### Chuyển động gợi ý và chủ đề Graphite

- Gợi ý có viền tương phản, giữ nguyên chữ có dấu và toàn bộ cụm. Nhãn bắt đầu chuyển động ngay từ vị trí đang hiện, theo ngón tay sau ngưỡng chạm, rồi tiếp tục bay lên và mờ dần theo tốc độ vuốt. Từ chỉ được chèn khi nhả một cử chỉ hợp lệ. Luồng vẽ dùng lại số đo nhãn và tôn trọng tùy chọn tắt hoạt ảnh của Android đối với phần bay sau khi nhả.
- **Chủ đề → Graphite** thêm giao diện tối tự vẽ, lấy cảm hứng từ hàng phím có đường gờ của BlackBerry. Nền than chì, đường gờ xám, nhãn màu kem và phím Enter nâu đồng. Lựa chọn Sáng/Tối/Tự động giữ cách lưu cũ và Graphite không đổi vị trí phím.
- Tiếng Việt và tiếng Anh ưu tiên cụm hai từ khi có nhiều lựa chọn trong cùng ngữ cảnh. Cụm 3–5 từ chỉ dùng ngữ cảnh khớp trong dữ liệu đi kèm hoặc chuỗi cặp từ đã học lặp lại đủ mạnh. Ưu tiên nhãn ngắn và dùng chữ đầu của từ kế tiếp làm điểm vuốt nếu từ đầu cụm đã được gõ hết. Học từ và tự sửa vẫn chạy trên máy.
- Đối chiếu [demo Z10](https://www.youtube.com/watch?v=IWxlp6jPLFc) và APK người dùng gửi (`com.ovehbe.keyboard`, 4.1904.3.16701). APK có từ điển `.ldb` XT9 Việt/Anh, `FlickSuggestionView` riêng, tùy chọn `dynamic_learning`, và cầu JNI `NuanceSDK` cho bộ đệm ngữ cảnh, danh sách ứng viên và học từ. Không suy ra được trọng số dự đoán hay thông số chuyển động chính xác của BlackBerry từ phân tích này.
- Build APK debug, 133 kiểm thử JVM, 7 kiểm thử Android Emulator API 36, lint 0 lỗi (47 cảnh báo). Đã kiểm tra và chụp giao diện Graphite ở `outputs/ibbkey-graphite.png`, quay thao tác vuốt chèn “đường về nhà” ở `outputs/ibbkey-graphite-flick.mp4`. Chưa đo độ mượt trên điện thoại thật hay benchmark độ chính xác với Laban Key. Thay đổi vẫn ở working tree của `feature/flick-predictions`.

### Thanh công cụ, vuốt đóng và tự sửa tiếng Việt

- Thanh công cụ phía trên mặc định bật. Bên trái lần lượt là Hoàn tác, Làm lại, Sao chép, Dán với icon vẽ lại theo ảnh tham khảo. Bỏ dải gợi ý từ và tùy chọn tương ứng, kể cả khi tắt vuốt lên. Hàng chuyển đổi chữ Trung/Nhật vẫn khả dụng theo bộ gõ.
- **Vuốt xuống để đóng bàn phím** mặc định bật. Cử chỉ bắt đầu ở thanh trên hoặc tay nắm mỏng khi tắt thanh công cụ. Cử chỉ hủy thao tác của nút lúc bắt đầu kéo và không tranh với vuốt ký hiệu từ phím chữ. Nút ẩn trong thanh điều hướng vẫn do hệ thống Android quản lý.
- **Học từ đã gõ** mặc định bật nếu chưa có lựa chọn, giữ cấu hình đã tắt. Thống kê từ/cặp từ chỉ nằm trên máy và hỗ trợ gợi ý vuốt lên lẫn xếp hạng lỗi tiếng Việt. Khi bật **Tự động sửa**, chỉ thay từ lúc đủ tín hiệu từ chính tả và ngữ cảnh, giữ từ hợp lệ hoặc hay dùng. Nhấn Xóa ngay sau khi tự sửa để lấy lại chữ gốc.
- Build APK debug đạt, 131 bài JVM, 7 bài Android Emulator API 36 và lint 0 lỗi (47 cảnh báo). Kiểm tra vuốt từ Hoàn tác đóng bàn phím mà không kích hoạt nút, cùng luồng sửa theo từ đã học và hoàn nguyên. Ảnh kiểm tra ở `outputs/ibbkey-toolbar-vuot-dong.png`. Chưa thử trên điện thoại thật hoặc đo với Laban Key. Thay đổi hiện ở working tree của `feature/flick-predictions`.

### Các mốc trước đó của nhánh tùy biến

- Fork `vanloc0301/luma-keyboard` lấy mã nguồn 0.5.1 tại `87211ca`. Nhánh `main` cục bộ theo `upstream/main`. Bản vuốt lên đã đẩy lên fork qua nhánh `feature/flick-predictions` tại `1d4cb2e`. Có thể lấy cập nhật của tác giả bằng `git fetch upstream` rồi `git merge upstream/main` trên nhánh tùy biến sau khi lưu thay đổi cục bộ.
- Bật trong **Chỉnh sửa và đề xuất → Vuốt lên để nhập từ** với **Đề xuất từ** đang bật. Nhãn gợi ý nằm trên phím chữ. Khi vuốt, nhãn theo chuyển động dọc rồi mờ dần lúc chèn. Dự đoán dùng từ điển và 169 mục ngữ cảnh biên soạn cục bộ, kèm thống kê cá nhân nếu đã bật học. Tính năng bỏ qua các trường mật khẩu, email, URL, chế độ riêng tư và trường yêu cầu tắt gợi ý.
- Build APK debug, 123 kiểm thử JVM, lint 0 lỗi và hai kiểm thử trên Android Emulator. Đã xác nhận vuốt tiếp từ sau dấu cách, thay tiền tố đang gõ và Telex thông thường. Chưa có số liệu độ mượt trên điện thoại thật hay so sánh độ chính xác trực tiếp với Laban Key.

### Toolbar, ký hiệu và học từ

- **Lựa chọn ưu tiên → Thanh công cụ phía trên** đưa Sao chép, Dán, Hoàn tác, Làm lại về bên trái và ngôn ngữ, dịch, giọng nói, clipboard, emoji về bên phải. Sao chép dùng trạng thái vùng chọn. Dán theo clipboard hệ thống và độc lập với lịch sử clipboard. Hoàn tác/Làm lại dùng lịch sử của ô nhập Android. Bố cục này có `@` và phím `.` cạnh Enter, giữ phím `.` để nhập `,`.
- **Lựa chọn ưu tiên → Hiện ký hiệu trên phím** dùng vị trí của hai lớp số và ký hiệu. Giữ phím hoặc vuốt xuống chọn ký hiệu, Shift thủ công đổi lớp. Vuốt lên vẫn chọn từ. Hai tùy chọn bố cục mặc định tắt.
- Dải gợi ý Việt dùng tối đa hai từ trước, có 68 mục bổ sung theo cặp từ và lùi về dữ liệu một từ. Khi đã bật học cục bộ, chuỗi từ chủ động chọn bằng vuốt lên hoặc trên dải gợi ý xác nhận dữ liệu học giống luồng gõ chữ. Chỉ lưu thống kê từ và cặp từ, bỏ qua vùng nhập nhạy cảm.
- APK debug và lint đạt (0 lỗi), 125 bài JVM và 4 bài Android Emulator đạt. Native xác nhận Sao chép/Dán khi tắt lịch sử clipboard, hoàn tác/làm lại trong EditText, vuốt lên thay tiền tố và ghi nhận cặp `hẹn → gặp` sau hai lần nhập. Kiểm tra bổ sung bằng cử chỉ thật trong emulator chèn đúng `@5#,`. Chưa kiểm tra trên máy thật hoặc so sánh trực tiếp với Laban Key. Các thay đổi bổ sung này hiện ở working tree.

### Gợi ý theo cụm từ và toolbar tinh gọn

- **Vuốt lên để nhập từ** mặc định bật khi chưa có lựa chọn đã lưu. Với ô văn bản hỗ trợ gợi ý Việt/Anh, chế độ vuốt tự ẩn dải gợi ý. Tắt vuốt sẽ dùng lại tùy chọn dải gợi ý của Luma. Chọn chữ Trung/Nhật và dải chuyển đổi trong bảng dịch vẫn hoạt động theo chế độ tương ứng.
- Khi có hai hoặc ba từ trước con trỏ, bộ dự đoán tra cụm theo ngữ cảnh dài nhất và khớp tiền tố đang gõ. Dữ liệu đi kèm gồm 87 ngữ cảnh cụm từ Việt và 63 ngữ cảnh Anh. Nếu đã bật học cục bộ, các cặp từ liên tiếp được dùng để dựng đoạn tiếp nối từ những lựa chọn lặp lại đủ mạnh. Dữ liệu lưu vẫn là thống kê từ/cặp từ. Nhãn trên phím rút gọn, bản xem khi kéo hiển thị cả cụm. Xác nhận lại ngữ cảnh hiện hành trước khi chèn.
- Toolbar bỏ nút ngôn ngữ. Nhóm phải theo thứ tự Dịch, Emoji, Clipboard và Voice. Đổi ngôn ngữ bằng vuốt ngang phím cách khi bật tùy chọn đổi ngôn ngữ. Hàng phím dưới mặc định Emoji, có công tắc thay bằng `@` và tự dùng `@` trong ô email.
- Build APK debug, lint 0 lỗi, 128 bài JVM và 5 bài Android Emulator đạt. Kiểm tra vuốt thay tiền tố của cụm Việt/Anh, giữ phần đầu câu và khôi phục dải gợi ý khi tắt chế độ vuốt. Chưa so sánh độ chính xác trực tiếp với Laban Key hoặc đo độ trễ trên điện thoại thật. Thay đổi mới nằm trong working tree của `feature/flick-predictions`.

### iBBKey và nhãn cụm từ đầy đủ

- Repo [vanloc0301/iBBKey](https://github.com/vanloc0301/iBBKey) đã tạo ở chế độ private và thêm remote `ibbkey`. Repo mới hiện trống. Nhánh `main` cục bộ tiếp tục theo `upstream/main` và thay đổi mới đang ở working tree của `feature/flick-predictions`.
- iBBKey dùng bộ xếp hạng riêng cho vuốt lên. Tra cứu tiền tố, lui về ngữ cảnh ngắn hơn, ưu tiên dấu đã gõ và dùng tần suất từ/cặp từ sau khi bật học. Đã đưa `WordSuggestions` và lớp `ContextSuggestions` về mã upstream. Điểm tích hợp nằm ở luồng đọc văn bản, trả nhãn và chèn tại IME. Công tắc **Đề xuất từ** gốc đã bỏ khỏi cài đặt, còn **Dải gợi ý** cho trường hợp dùng chế độ truyền thống.
- Nhãn đầy đủ được bố trí qua nhiều phím khi cần. Nhãn điểm thấp hơn nhường chỗ khi bị chồng. Dấu nhỏ dưới cụm chỉ phím bắt đầu vuốt. Emoji chỉ còn ở hàng dưới. Khi dùng `@` thay Emoji, giữ `@` ở ô văn bản thường để mở Emoji. Dán dùng hình clipboard giấy. Lịch sử clipboard dùng biểu tượng đồng hồ.
- Phân tích tĩnh gói Laban Key 26.09.01 do người dùng cung cấp. Hai từ điển Việt/Anh có magic `9bc13afe`, định dạng v2 của LatinIME. `Suggest.h` tạo ngữ cảnh từ trước đó, truyền thông tin vùng chạm và có nhánh lấy gợi ý từ từ điển lịch sử. Điểm vào JNI có gợi ý và đọc/ghi n-gram. Bằng chứng `ev_cefbc3a16b8f644d4932aadb156bbaf23090290c6f457fd99190cb8e3ced6885` (Suggest.h) và `ev_d6811f620c2474a1727f67c402a1b1674163321870c940e3c8a1d35c7a7da3b9` (BinaryDictionary). Trọng số native đầy đủ và độ chính xác tương đối chưa được kiểm chứng.
- Build APK debug và lint 0 lỗi. 129 bài JVM và 5 bài Android Emulator đạt. Thử vuốt chèn cụm Việt/Anh với cờ `suggestWords=false` cũ. Ảnh bản chạy nằm ở `outputs/ibbkey-goi-y-day-du.png`. Chưa kiểm thử trên điện thoại thật.

## Giai đoạn hiện tại / Đã làm
- User yêu cầu lần lượt bộ gõ→học/gợiý→kích thước→dịch; sau đó chê bố cục dịch lớn và yêu cầu Space theo ngôn ngữ. Đã triển khai, build/test và cài Redmi.
- Telex/VNI chuyển â↔ă/ô↔ơ/ư/ươ/d→đ trễ,6tones/case/restore/undo/escape; laamsw→lắm, yeue/yeeu→yêu, lội kéo dài không chạy dấu. Native19/19 ở0.5.0, engine không đổi0.5.1.
- OPPO SMS metadata0xac041/0x44000004: bỏ cấm compose SHORT_MESSAGE; NO_SUGGESTIONS vẫn tắt trợ giúp/học.106unit checkpoint policy; user bảo để họ thử SMS sau, không chạm draft. OPPO nay đã cậpnhật0.5.1, chưa test lại SMS theo thỏa thuận.
- Học opt-in defaultOFF, counts2000từ/4000cặp có giới hạn; Space→từ sau xác nhận, undo/cursor/field/paste/voice reset, epoch chặn stale sau disable/clear. IO batch250ms/32events/channel128; decodeflowDefault, rankingworker. Không câu thô/app/người nhận/server. Chỉ ngôn ngữ có corpus/glideTag (8nhóm), không CJK. Native lumina3lần→1từ→qua mở lạiapp→gợiýLumina→clear0từ, restoredOFF. Từ điển tay độc lập.
- Gợi ý accentfold prefix/case dedup/tần suất/ngữ cảnh, giữ từđang gõ và correction bảo thủ. Không phải model ngôn ngữ/humanqualityGboard; chưa benchmarkhistory lớn.
- Size: dọc42–76/ngang28–48 riêng; mặt phím70–115/khe dọc2–12/font riêng; preview/reset, clamp màn/parent để giữ footer. Unit nativegraphics min/max/onehand/limits/persistence; Redmi4nút tăng→103/105/105/7 rồi giảm100/100/100/6, preview đãxem. Chưa fullma trận máy/fontScale.
- Dịch MLKit17.0.3 >=50ngôn ngữ, downloadmodel explicit WiFi/current, localtext/nohistory/SDKmetricsdisclosed/officialbadge. SeparateEditableInputConnection/InputSession, CJK/glide riêng không rò host, token+fieldguard, modelSDK không cancel tải thật (UI Hủy chờ nói rõ), timeout/retry/close.
-0.5.1 theo phản hồi: toolbar40dp(ngang36)+source44dp, preview28dp chỉ khi cần, Chèn/Tải/Hủy trên thanh, Xclear và preview mở rộng; bỏ stripLatin trống/footer42portrait. Mainkeyboard không đổi. Space nhãn toàncatalog Việt/Anh/Trung/Nhật/Nga…, emoji search nhãn riêng.

- Thanh trên 2 trường hợp: tắt Dải gợi ý → hàng nút chia đều; bật → nút lưới 4 ô (kiểu SwiftKey/iOS 26) cuối phải, bấm mở hàng nút + ✕, gõ tự thu. Vạch ngăn gợi ý cố định.
- Theme "Kiểu iOS 26" (mặc định bật): bo góc trên, phím bo tròn đồng màu không bóng, cách trống, Return ↵ xám, blur nếu máy hỗ trợ. Native sáng/tối đã chụp; theme máy trả về Tự động.
- Ngang iOS 26: quả cầu ở lề trái ngang hàng dưới, hàng dưới 123·emoji·cách·↵ (ảnh Luma-0.6.1-landscape-ios26.png).
- Độ nhạy: IME gõ nhanh 0 jank, p99 6ms @120Hz; cache Vibrator/AudioManager.
- 153/153 unit, build + lint 0 lỗi.

## Tiếp theo
1. Theme iOS 26: đã có nền kính (tint bán trong suốt + setBackgroundBlurRadius, Redmi hỗ trợ blur), bo 4 góc, bảng dịch/clipboard/giọng nói/viết tay trong suốt theo nền. Chưa thấy native: hàng emoji gần đây (chỉ hiện khi thanh gợi ý trống và có emoji gần đây); clipboard/giọng nói/viết tay chưa chụp.
2. Chất lượng gợi ý/sửa từ như Laban + giao diện thanh gợi ý; cân nhắc mở restoreForeign cho mọi ô (sau khi có bộ đo).
3. Chưa native: trackpad trên app nhắn tin/web, smart touch mới, glide/undo với direct typing, OPPO (chưa cài 0.6.x, vẫn chờ thử SMS 0.5.1); dịch online thật khi có key.

## Lưu ý
- Redmi 7e34b69b. Helper work/qa-060.py (Gõ thử) và work/qa-061-browser.py <package> <chuỗi...> (gõ vào ô đang focus của app khác, đọc EditText). Build `.\gradlew.bat :app:assembleRelease :app:testReleaseUnitTest :app:lintRelease`, ký scripts/sign-personal-release.ps1. Khóa .signing không đưa Git.
- Repo public daitn02/luma-keyboard; Release vẫn 0.4.1.
