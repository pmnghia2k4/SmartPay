# Tiến độ đồ án SmartPay · 22/12/2026

**Ứng dụng Android SmartPay tích hợp AI giúp quản lý chi tiêu cá nhân**

Phạm Minh Nghĩa · 2255010149 · 22CN4 · Khóa 2022–2027  
Khoa Công nghệ thông tin · Trường Đại học Kiến trúc Hà Nội  
Giảng viên hướng dẫn Nguyễn Văn Sơn

## Trạng thái hiện tại

SmartPay 1.6.0 (mã phiên bản 13) đã cài và mở thành công trên OPPO CPH2457. [APK dùng để trình diễn](../output/SmartPay-1.6.0.apk) là bản debug của ứng dụng chính. Chức năng cốt lõi đã đủ để trình diễn từ lúc đăng ký, nhập số dư, lập ngân sách, ghi chi tiêu, xác nhận danh mục đến xem tổng kết và dự báo. Cần xử lý hai lỗi ưu tiên cao trước khi mở rộng thử nghiệm.

| Hạng mục | Phần đã triển khai | Việc còn lại |
|---|---|---|
| Tài khoản và hồ sơ | Trang chủ khách, đăng ký kèm điều khoản, đăng nhập, khôi phục mật khẩu, chỉnh hồ sơ, chủ đề sáng/tối | Đo lại khả năng gửi email khi có nhiều người dùng |
| Ví và giao dịch | Số dư ban đầu, điều chỉnh, cảnh báo âm, thu chi, sửa, xóa, chuyển nội bộ, hoàn tiền và phí | Xử lý điều chỉnh ví khi có khoản tạm tính |
| Thông báo ngân hàng | Chọn nguồn, lọc quảng cáo và giao dịch thất bại, hàng đợi, kiểm tra trùng, xác nhận giao dịch | Đo trên nhiều ứng dụng ngân hàng và dòng máy. Việc ghi tự động phụ thuộc thông báo Android chuyển đến |
| Ngân sách | Hạn mức theo tháng độc lập với ví, danh mục tự tạo, cảnh báo từ 90%, tổng kết, chia lại hạn mức | Mở kế hoạch đúng tháng cho các khoản cũ chưa thể phân loại |
| AI và lời nhắc | Phân loại ngoại tuyến, học từ xác nhận, dự báo cuối tháng, gợi ý mức chi mỗi ngày, nhắc tối đa một lần trong ngày nếu còn giao dịch cần phân loại | Ưu tiên kiểm tra các khoản làm thay đổi cảnh báo. Đánh giá dự báo khi có khoản chi định kỳ lớn |
| Dữ liệu và Admin | SQLite theo tài khoản, Supabase Auth, PostgreSQL, Realtime, danh sách người dùng, khóa và mở khóa, nhật ký quản trị, kiểm tra hệ thống | Xác minh đồng bộ qua máy chủ thật trên hai thiết bị và kiểm tra lại khóa tài khoản trong môi trường triển khai |

## Tiến độ AI

Ba ưu tiên AI đã triển khai trong 1.6.0. Tập huấn luyện tăng từ 780 lên 1.065 mô tả. Bộ phân loại kết hợp ngữ cảnh, từ khóa và TF-IDF với hồi quy logistic. Ngoài bốn danh mục mặc định, ứng dụng nhận diện tám nhóm để ghép với ngân sách tự đặt tên gồm Học tập, Y tế, Giải trí, Du lịch, Thể thao, Điện thoại, Thú cưng và Quà tặng. Chỉ ngân sách có hạn mức dương của tháng phát sinh mới được gợi ý.

Giao dịch mới được lưu để kiểm tra chưa được dùng làm mẫu học. Người dùng có thể chấp nhận, sửa hoặc xác nhận sau. Dữ liệu lịch sử từ các phiên bản trước vẫn được giữ nguyên vì không có thông tin tách lựa chọn chủ động khỏi gợi ý đã lưu.

| Bộ mô tả tự soạn | Gợi ý đúng | Gợi ý sai | Để trống |
|---|---:|---:|---:|
| 100 mẫu cũ · 1.5.4 | 63 | 3 | 34 |
| 100 mẫu cũ · 1.6.0 | 63 | 0 | 37 |
| 60 mẫu ngân sách tự tạo · 1.6.0 | 42 | 0 | 18 |

Trên bộ cũ, số gợi ý đúng được giữ nguyên và số gợi ý sai giảm ba. Trên bộ mới, 42/48 khoản có danh mục được nhận diện đúng (87,5%). Sáu khoản còn phải chọn tay và cả 12 mô tả mơ hồ được để trống. Các kết quả này chưa đại diện cho dữ liệu ngân hàng thực tế. [Xem báo cáo AI từng mẫu](../output/SmartPay-1.6.0-Danh-gia-AI.html).

## Kiểm thử và giới hạn xác minh

| Nguồn kết quả | Kết quả | Phạm vi |
|---|---|---|
| [Android JVM](../app/build/reports/tests/testQaUnitTest/index.html) | 154/154 đạt | Lần kiểm tra logic 1.6.0 |
| SmartPay Test trên OPPO | 116/117 bài có sẵn đạt | Một bài cũ thiếu bước xác nhận gợi ý. Luồng tương đương đã đạt khi thử lại đúng thao tác mới |
| [Kiểm tra liên kết](../output/Kiem-tra-lien-ket-1.6.0/Bao-cao.md) | 7 phép kiểm tra bổ sung | Tái hiện các vấn đề bên dưới bằng dữ liệu giả, bao gồm hai ví SQLite trên một máy |
| [Android Lint](../app/build/reports/lint-results-debug.html) | 0 lỗi, 24 cảnh báo | Bản debug |
| [Web Admin](../admin-web/tests/) | 8/8 bài cơ sở dữ liệu và 6/6 bài giao diện đạt | Chạy lại ngày 22/12 với PGlite và dịch vụ giả lập |

## Thứ tự xử lý trước lần trình diễn tiếp theo

1. **Cao · Điều chỉnh ví.** Khi bỏ qua khoản tạm tính 100.000đ sau khi chốt ví về 1.000.000đ, số dư tăng sai lên 1.100.000đ. Cần xử lý khoản tạm tính trước khi lưu mốc điều chỉnh và kiểm tra lại sau đồng bộ.
2. **Cao · Tháng cũ thiếu ngân sách.** Cho phép mở kế hoạch đúng tháng từ giao dịch đang chờ và quay lại phân loại mà không đổi ngày hoặc số tiền.
3. **Trung bình · Bộ lọc.** Khi lọc Hoàn tiền, số trên thẻ cần kiểm tra phải bằng số giao dịch mở ra.
4. **Trung bình · Gợi ý điều chuyển.** Nếu một khoản chưa xác nhận khiến danh mục vượt ngưỡng, ưu tiên cho người dùng kiểm tra khoản đó trước khi đề xuất chuyển hạn mức. Tổng chi vẫn bao gồm số tiền đã ghi.

## Hồ sơ đồ án

Khung thuyết minh gồm bốn chương. Đã có lịch sử soạn chương 1 và 2, nhưng chưa tìm thấy bản Word hoặc PDF mới nhất trong thư mục dự án để đối chiếu. Cần cập nhật tài liệu theo phiên bản 1.6.0, hoàn thiện hai chương sau, bổ sung sơ đồ kiến trúc và dữ liệu, kết quả kiểm thử, giới hạn AI và kịch bản bảo vệ. Chưa đủ cơ sở để chấm tỷ lệ hoàn thành toàn bộ hồ sơ.
