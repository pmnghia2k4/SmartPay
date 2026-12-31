# SmartPay · Tiến độ sản phẩm ngày 15/12/2026

> **Cập nhật ngày 16/12/2026** — [SmartPay 1.1](../README.md#smartpay-11--sửa-và-phân-loại-giao-dịch) đã triển khai ưu tiên 1 gồm sửa giao dịch, chuyển nội bộ, hoàn tiền và phí. Cả 126 kiểm thử logic Android và 79 kiểm thử trên OPPO đều đạt. Bản chính đã được cài cập nhật và mở thành công. Việc đồng bộ thay đổi qua Supabase giữa hai điện thoại thật vẫn cần kiểm tra. Phần dưới ghi lại hiện trạng ngày 15/12.

**SmartPay đủ để trình diễn đồ án và thử nghiệm với một nhóm nhỏ.** Trước khi mở rộng, cần ưu tiên độ đúng của sổ giao dịch. Một khoản chuyển giữa hai tài khoản cá nhân có thể làm tăng cả thu và chi, kéo theo sai lệch ngân sách và dự báo.

Người dùng có thể lập kế hoạch tháng, ghi tay hoặc nhận giao dịch từ thông báo, xác nhận danh mục, xem ngân sách và dự báo, rồi tổng kết và lập kế hoạch tháng sau. Trên web, quản trị viên có thể tra cứu, khóa và mở khóa tài khoản, xem nhật ký và theo dõi trạng thái dịch vụ.

### Hai thay đổi mới nhất

- **Lời nhắc phân loại** có công tắc trong Cá nhân, cho chọn giờ, chỉ nhắc khi còn khoản chi hôm nay cần phân loại. Chạm vào thông báo sẽ mở đúng danh sách hôm nay. Đã thử hẹn theo đồng hồ trên OPPO. Giới hạn một lần mỗi ngày áp dụng riêng cho từng tài khoản trên từng thiết bị.
- **Đọc nhiều định dạng ngân hàng** đã có [bảng đối chiếu 10 nhóm mẫu](Thong-bao-ngan-hang.md). Bốn nhóm có tài liệu minh họa và sáu nhóm dùng cú pháp mô phỏng. Các bài thử dùng dữ liệu giả. Chưa có số đo tỷ lệ nhận đúng của từng ứng dụng ngân hàng trên thiết bị thật.

## 1. Đối chiếu với bảng 2.2 của thuyết minh

Trong 12 mục của bản tháng 11, F09 đã được chủ động bỏ khỏi giao diện. Cả 11 mục còn lại đều có phần triển khai. Bảng dưới phân biệt chức năng đã xây dựng với mức kiểm chứng hiện tại.

| Mã | Sản phẩm hiện có | Điểm cần kiểm tra hoặc giới hạn |
|---|---|---|
| F01–F03 | Ghi thu chi theo ngày, lọc giao dịch, chọn và xác nhận danh mục từ ngân sách tháng | Sau khi lưu, trang chi tiết cho đổi danh mục và xóa. Chưa thấy thao tác sửa trực tiếp số tiền, nội dung và ngày của giao dịch đã lưu. |
| F04–F05 | Ngân sách tự đặt tên, cảnh báo từ 90%, tổng kết và lập kế hoạch tháng tới | Kiểm thử đã bao gồm cảnh báo, chuyển hạn mức và mở tổng kết khi phân loại xong. |
| F06–F08 | Nhận thông báo, lọc quảng cáo và giao dịch lỗi, chống trùng, tính khoản chưa phân loại và khoản tạm tính | Đã thử 1.000 giao dịch mô phỏng, nhận lại thông báo và đối chiếu giao dịch thẻ. Vẫn cần đo tỷ lệ bỏ sót và ghi trùng với nhiều ngân hàng. SmartPay không thể tự khôi phục thông báo mà Android chưa chuyển và đã biến mất. |
| F09 | Có mã sao lưu tệp, đã ẩn lối vào theo yêu cầu | Không tính là hạng mục còn nợ. Đồng bộ theo tài khoản thuộc F10. |
| F10 | Đăng ký, điều khoản, đăng nhập, hồ sơ, quên mật khẩu, ví SQLite riêng và đồng bộ Supabase | Kiểm thử luồng khôi phục dùng dịch vụ giả lập. Chưa kiểm chứng lại việc nhận thư thật. Dịch vụ gửi thư riêng đang tạm hoãn theo lựa chọn của người dùng. |
| F11 | Website Admin có tra cứu, khóa và mở khóa có lý do, nhật ký và kiểm tra dịch vụ. Android theo dõi trạng thái Realtime | Đã kiểm tra cục bộ và mô phỏng đăng xuất trên OPPO. Cần thử liên thông với tài khoản thử trên Supabase thật. Khi điện thoại ngoại tuyến, lệnh khóa đến máy sau khi có kết nối. |
| F12 | Phân loại ngoại tuyến, học từ lựa chọn đã xác nhận, dự báo cuối tháng, cảnh báo vượt và gợi ý điều chuyển hạn mức | Đã đo bộ phân loại chung và thử dự báo theo kịch bản. Chưa có số đo độ chính xác cá nhân hóa hoặc dự báo trên lịch sử thật. |

## 2. Kết quả kiểm tra

| Hạng mục | Kết quả | Phạm vi |
|---|---:|---|
| Android trên JVM | 120/120 đạt | Gồm bộ mẫu ngân hàng, lịch nhắc và 180 lần dự báo mô phỏng. |
| OPPO CPH2457 | 72/72 đạt | Bản SmartPay Test riêng, dùng ví thử. Có kiểm tra ghi nhận nhiều nguồn và quét lại. |
| PostgreSQL cục bộ | 5/5 đạt | Quyền truy cập, trạng thái tài khoản, nhật ký và cấu hình Realtime mô phỏng. |
| Giao diện Admin | 6/6 đạt | Vitest với dịch vụ Supabase giả lập. |

Bản Android debug, QA và web Admin đều biên dịch thành công. Kiểm tra mã web đạt. Android Lint trên bản debug ghi nhận 0 lỗi và 25 cảnh báo, gồm 14 gợi ý dùng KTX, 7 tài nguyên chưa sử dụng, 2 gợi ý quản lý phiên bản thư viện, 1 nhãn thừa và 1 cảnh báo về trạng thái danh sách trong Compose. Chưa xác minh bản Android ký phát hành hay địa chỉ web công khai.

- [Kết quả Android trên JVM](../app/build/reports/tests/testQaUnitTest/index.html) · [Android Lint](../app/build/reports/lint-results-debug.html) · [Các bài kiểm thử Admin](../admin-web/tests/)
- [APK dùng để phát triển](../app/build/outputs/apk/debug/app-debug.apk) · [Mã SQL của dự án](../supabase/migrations/)

Các liên kết trong thư mục build phụ thuộc vào lần biên dịch trên máy và có thể thay đổi sau khi chạy lại.

## 3. Chất lượng phân loại

Tập huấn luyện có 166 mô tả. Tập đánh giá có 100 mô tả, gồm 80 thuộc bốn danh mục và 20 trường hợp kỳ vọng để trống. Không tìm thấy chuỗi trùng hoàn toàn giữa hai tập sau khi chuẩn hóa chữ, dấu và khoảng trắng.

| Phương pháp | Đã gợi ý | Đúng | Sai | Để trống | Đúng trong số gợi ý |
|---|---:|---:|---:|---:|---:|
| Chỉ từ khóa | 22 | 20 | 2 | 78 | 90,9% |
| Từ khóa và mô hình TF-IDF, hồi quy logistic | 46 | 39 | 7 | 54 | 84,8% |

Mô hình kết hợp thêm 19 gợi ý đúng và 5 gợi ý sai. Trong 54 mẫu để trống, 16 mẫu được để trống đúng yêu cầu và 38 mẫu có danh mục nhưng bị bỏ sót. Ví dụ “mua hạt cà phê đóng gói trên Shopee” được gợi ý Ăn uống thay vì Mua sắm. Chỉ số 84,8% áp dụng cho 46 lần gợi ý của bộ phân loại chung. Các gợi ý cá nhân và bước lọc danh mục theo ngân sách cần được đo riêng.

Trong 20 mô tả Mua sắm, bộ phân loại gợi ý đúng 6 trường hợp. Ba nhóm còn lại gồm Ăn uống, Di chuyển và Nhà ở đều có 11/20 trường hợp đúng. Nên bổ sung ví dụ mua hàng qua sàn, tên cửa hàng và nội dung dễ lẫn với ăn uống. Giữ một tập đánh giá độc lập để đo đồng thời số lần có gợi ý và tỷ lệ gợi ý đúng.

[Xem từng mô tả trong báo cáo phân loại](../ml/expense-evaluation.html) · [Mã kiểm thử](../app/src/test/java/com/example/smartpay/ExpenseEvaluationTest.kt)

## 4. Dự báo cuối tháng

Mỗi kịch bản sử dụng 12 tháng của năm 2025 và có thêm 56 ngày lịch sử trước đầu năm. Tại cuối các ngày 7, 15 và 23, bài thử chỉ đưa những khoản đã biết vào hàm dự báo của ứng dụng. Mỗi ô là trung bình của 12 sai số tuyệt đối, tính bằng đồng và làm tròn. Giá trị nhỏ hơn tốt hơn.

| Kịch bản giả lập | Ngày 7 | Ngày 15 | Ngày 23 | Bình quân đơn giản ngày 15 |
|---|---:|---:|---:|---:|
| Chi đều mỗi ngày | 0 | 0 | 0 | 0 |
| Chi nhiều vào cuối tuần | 104.196 | 57.951 | 32.775 | 82.667 |
| Trả tiền nhà đầu tháng | 3.496.713 | 1.564.834 | 495.522 | 3.083.333 |
| Chi cách bốn ngày | 91.275 | 69.835 | 48.396 | 106.889 |
| Chi lớn vào một số tháng | 688.040 | 514.471 | 412.688 | 375.000 |

Cột đối chiếu lấy tổng chi đến hết ngày 15 chia 15 rồi nhân số ngày của tháng. Các kịch bản sử dụng lần lượt 100.000 đ mỗi ngày, 70.000 đ ngày thường và 230.000 đ cuối tuần, 80.000 đ mỗi ngày cộng 3 triệu đ vào ngày 2, 260.000 đ mỗi bốn ngày, và 90.000 đ mỗi ngày cộng 1,5 triệu đ ngày 26 trong tháng 3, 7 và 11.

**Vấn đề lớn nhất là tiền nhà đã thanh toán.** Mức chi lớn đầu tháng đã nằm trong tổng thực chi và còn ảnh hưởng tới bình quân dùng cho các ngày sau. Kết quả ngày 15 cao hơn thực tế trung bình 1.564.834 đ. Khi có khoản đột xuất, SmartPay cũng sai nhiều hơn cách tính bình quân đơn giản ở ngày 15. Các kết quả này chỉ mô tả kịch bản giả lập.

Bài thử kiểm tra cả việc số tiền của tương lai không làm thay đổi dự báo tại ngày chốt. Chạy lại trên Windows bằng `./gradlew.bat :app:testQaUnitTest --rerun --offline`. Các dòng `FORECAST_REPLAY` nằm trong XML của [ForecastReplayTest](../app/build/test-results/testQaUnitTest/TEST-com.example.smartpay.ForecastReplayTest.xml). Mỗi dòng ghi kịch bản, ngày chốt, số tháng, tổng thực chi, tổng sai số tuyệt đối, tổng sai số có dấu và tổng sai số tuyệt đối của cách tính đối chiếu.

[Mã mô phỏng](../app/src/test/java/com/example/smartpay/ForecastReplayTest.kt) · [Hàm dự báo trong ứng dụng](../app/src/main/java/com/example/smartpay/data/SpendingForecast.kt)

## 5. Thứ tự cải thiện sản phẩm

| Thứ tự | Vấn đề | Đề xuất và cách nghiệm thu |
|---|---|---|
| 1 | [Giao dịch](../app/src/main/java/com/example/smartpay/data/WalletModels.kt) hiện chỉ có hai chiều thu hoặc chi. | Cho người dùng xác nhận hai giao dịch là chuyển nội bộ và có thể hủy ghép. Chuyển 1 triệu đồng giữa hai tài khoản của mình phải giữ lịch sử, không tăng thu, chi, ngân sách hay dự báo. Phí thực trả vẫn tính vào chi. Không tự ghép chỉ vì trùng số tiền. |
| 2 | [Màn hình chi tiết](../app/src/main/java/com/example/smartpay/ui/SmartPayApp.kt) chưa cho sửa số tiền, ngày và nội dung. [Ngày tự ghi](../app/src/main/java/com/example/smartpay/data/NotificationInbox.kt) lấy từ giờ đăng thông báo. | Cho sửa trên bản ghi gốc và giữ khóa chống trùng. Thử một khoản mua ngày cuối tháng bị báo muộn vào hôm sau. Sau khi sửa, hai tháng phải cập nhật đúng và quét lại không tạo bản sao. |
| 3 | Độ bao phủ của thông báo thật chưa được đo. | Thử với người dùng tự nguyện trên các ngân hàng và thiết bị khác nhau. Đối chiếu số khoản đúng, bỏ sót, ghi trùng, sai tiền, sai chiều và sai ngày. Tách riêng thông báo bị ẩn, thanh toán thẻ và hoàn tiền. Chỉ lưu mẫu đã thay dữ liệu cá nhân. |
| 4 | AI bỏ sót nhiều mô tả và dự báo dễ lệch khi có chi định kỳ. | Tách tiền nhà, học phí và các khoản đã trả định kỳ khỏi mức chi thường ngày. Chỉ cộng kỳ chưa trả vào dự báo. Đo lại ngày 7, 15, 23 trên tháng chưa dùng để hiệu chỉnh. Đo tỷ lệ người dùng chấp nhận gợi ý theo danh mục tự tạo. |
| 5 | Chưa kiểm chứng đầy đủ luồng liên thông và phát hành. | Thử đăng ký, nhận thư khôi phục, khóa khi đang mở app, khóa khi mất mạng, mở khóa rồi đồng bộ hai máy bằng tài khoản thử. [Đồng bộ](../app/src/main/java/com/example/smartpay/cloud/WalletSyncWorker.kt) hiện tải lại lịch sử theo từng trang. Đo thời gian và dung lượng khi ví lớn trước khi chuyển sang tải phần thay đổi. Kiểm tra bản Android ký phát hành và website triển khai thực tế. |

## 6. Báo cáo đồ án

Trong bản trích xuất ngày 20/11, bảng 2.2 còn ghi F10–F12 chưa triển khai. Cập nhật chương 1–2, gồm bảng 2.1–2.3, kiến trúc, sơ đồ dữ liệu, lời nhắc và cách nhận thông báo. Theo bố cục bốn chương, chương 3 trình bày triển khai Android, Supabase, web và AI. Chương 4 trình bày kiểm thử, sai số và hạn chế. Chưa tìm thấy tệp Word/PDF SmartPay hoàn chỉnh trong thư mục output để xác nhận phiên bản mới nhất.

[Bố cục bản tháng 11](../build/report-template-2026-11-20/pdf-reexport/text-05.txt) · [Bảng 2.2 đã trích xuất](../build/report-template-2026-11-20/pdf-reexport/text-13.txt)
