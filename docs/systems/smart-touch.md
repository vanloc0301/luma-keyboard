# Chạm phím thông minh (mở rộng vùng chạm vô hình)

Giao diện phím không đổi. Chỉ cách hiểu một cú chạm gần ranh giới phím thay đổi theo ký tự có khả năng xuất hiện tiếp theo. Đây là kỹ thuật "key-target resizing" kiểu iOS, không phải gợi ý từ.

## Công thức
Với cú chạm (x, y) rơi vào phím `p`, mỗi phím `k` lân cận được chấm điểm:

```
score(k) = -½·((x−cx_k)/(σx·w_k))² − ½·((y−cy_k)/(σy·h_k))²  +  λ·ln( (P(k|tiền tố) + φ·Pmax) / ((1+φ)·Pmax) )
```

- Vế trái là xác suất vị trí: phân phối Gaussian quanh tâm phím, có độ lệch chuẩn tỷ lệ với kích thước phím.
- Vế phải là xác suất ngôn ngữ, lũy thừa λ, có sàn φ để chữ ít gặp vẫn gõ được.
- `P(k|tiền tố)` lấy từ `NextKeyModel`: tổng tần suất các từ trong từ điển bắt đầu bằng `tiền tố+k`. Với Telex/VNI, tiền tố được render (tiếng Việt có dấu) trước khi tra. Khi tiền tố rỗng, mô hình dùng phân bố chữ đầu từ.

**Ràng buộc an toàn** (mỏ neo, theo Gunawardana và cộng sự, IUI 2010):
1. Chạm trong ô giữa ±`anchor` (theo tỷ lệ kích thước phím) thì luôn ra đúng phím đó.
2. Phím `k` chỉ được chọn khi cú chạm nằm trong phím `k` nới thêm `growX`/`growY`, tức không bao giờ nhảy qua hẳn một phím.
3. Phải có `P(k) > minRatio · P(p)` và `score(k) > score(p) + margin`.

## Tham số (`TouchParams.forLanguage`)
| Tham số | Telex/VNI | Latin (English…) |
|---|---|---|
| anchor | 0.30 | 0.20 |
| σx / σy | 0.40 / 0.38 | 0.40 / 0.38 |
| λ | 0.38 | 0.60 |
| φ | 0.025 | 0.025 |
| margin | 0.10 | 0.25 |
| growX / growY | 0.18 / 0.12 | 0.30 / 0.20 |
| minRatio | 1.5 | 1.5 |

## Cách đo (`TouchFormulaResearchTest`, chạy với `LUMA_TOUCH_RESEARCH=1`)
- **Dữ liệu:** từ lấy mẫu theo tần suất từ `glide/vi.tsv` và `glide/en.tsv`; tiếng Việt chuyển sang phím Telex thô.
- **Bàn phím:** lưới tỷ lệ phím iPhone (cao/rộng 1.35).
- **Nhiễu chạm:** Gaussian, 4 mức:
  - low: σ 0.20w/0.14h
  - mid: 0.28w/0.18h
  - high: 0.36w/0.24h
  - thumb: như mid, kèm lệch xuống 0.12h
- **Vòng kín:** ngữ cảnh dùng các phím đã giải mã, không dùng chữ đúng.
- **Tối ưu:** trên lưới tham số, với tập train (corpus seed 11) và tập kiểm tra riêng (corpus seed 29). Hàm mục tiêu = lỗi phím trung bình ở các mức low/mid/thumb + 0.5 × tỷ lệ chạm đúng bị đổi sai.

### Kết quả trên tập kiểm tra (lỗi phím → sau; lỗi từ → sau)
| | Phím thường | Công thức cũ | + chữ đầu từ | Tham số mới (chỉ English) |
|---|---|---|---|---|
| Telex mid | 7.94% | 5.92% | **5.40%** | (5.34%, gây hỏng nhiều hơn → không dùng) |
| Telex thumb | 9.20% | 6.90% | **6.31%** | |
| Telex từ, mid | 31.1% | 22.7% | **20.8%** | |
| English mid | 7.99% | 4.74% | 4.42% | **3.83%** |
| English thumb | 9.25% | 5.48% | 5.07% | **4.42%** |
| English từ, mid | 29.7% | 17.3% | 16.2% | **13.8%** |
| low (cả hai) | ~1.1% | 0.5–0.8% | 0.5–0.65% | 0.52% |

Đây là mô phỏng, không phải đo trên người thật. Chạm thật có lệch hệ thống theo từng người và từng tư thế cầm.

## Thay đổi so với 0.6.0
- Có xác suất cho chữ đầu từ. Trước đây phím đầu tiên của mỗi từ không được hỗ trợ.
- Xác suất được tính đồng bộ ngay lúc chạm, có cache theo tiền tố. Trước đây chúng được xóa ở mỗi phím rồi tính lại bất đồng bộ, nên khi gõ nhanh có thể giải mã với bảng rỗng.
- Tham số tách theo ngôn ngữ.

## Hướng tiếp theo
- Học độ lệch chạm riêng của từng người cho từng phím, chỉ lưu trên máy và có thể tắt hoặc xóa (Yin và cộng sự, 2013). Mức "thumb" cho thấy lệch hệ thống làm lỗi tăng rõ.
- Đưa ngữ cảnh từ trước (bigram) vào xác suất chữ đầu từ.
- Đo trên máy thật bằng cách ghi tọa độ chạm ẩn danh trong màn Gõ thử, không lưu nội dung.
