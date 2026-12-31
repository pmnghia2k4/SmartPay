# SmartPay | Đối chiếu thông báo ngân hàng

Cập nhật ngày 15/12/2026

SmartPay đọc phần văn bản mà Android chuyển đến từ các ứng dụng người dùng đã chọn. Ứng dụng dùng chung bộ quy tắc nhận diện cho mọi nguồn. Tên ngân hàng trong bảng giúp phân loại ca kiểm thử. Tên này không được dùng để tự bật nguồn hoặc quyết định một khoản thu chi.

## Mức độ kiểm chứng

Các tài liệu dưới đây minh họa cách ngân hàng trình bày thông tin. Một số tài liệu dành cho doanh nghiệp hoặc cho màn hình bên trong ứng dụng. Nội dung trên thanh thông báo Android có thể ngắn hơn, bị che hoặc đã đổi theo phiên bản. Các bài kiểm thử chỉ dùng số tiền, mã và tài khoản giả lập.

| Nguồn công khai | Điều đã đối chiếu | SmartPay xử lý |
| --- | --- | --- |
| [Vietcombank · VCB Digibank](https://www.vietcombank.com.vn/-/media/Project/VCB%20Sites/VCB/KHCN/KHCN_Quick%20Access/TIN%20TUC%20NOI%20BAT/2024/Thang%2011/Banner%20Digi/HDSD%20Chia%20se%20bien%20dong%20so%20du.pdf) | Thông báo chia sẻ có phần thay đổi kèm thời điểm và mã Ref gồm ba nhóm số. | Giữ đầy đủ ba nhóm để phân biệt các giao dịch. Chỉ tự ghi dạng này khi có dấu, thời điểm và đơn vị VND rõ ràng. Mẫu không kèm đơn vị tiền trong tài liệu là ca kiểm thử bỏ qua. |
| [TPBank · eBank X, trang 40](https://tpb.vn/wps/wcm/connect/5bd8d459-236f-480d-8623-5a7f169e81dc/eBankX%2Bt%C3%ADnh%2Bn%C4%83ng.pdf?CVID=mX9-BV6&MOD=AJPERES#page=40) | Màn hình thay đổi số dư tách phát sinh, số dư khả dụng và diễn giải. | Dùng số tiền có dấu ở trường PS, loại số dư. Bỏ qua cách ngăn nhóm số không rõ nghĩa. |
| [Techcombank · Hướng dẫn TCB OTP, trang 7](https://techcombank.com/content/dam/techcombank/public-site/documents/articles/tcb-bb-hdsd-thong-bao-bien-dong-so-du-180222-ohjk0-pdf-cc5984774b.pdf#page=7) | Chi tiết có số tài khoản, số tiền GD và số dư. Bản xem trước có thể chỉ báo có biến động. | Đọc khi phần thông báo có đủ số tiền và chiều. Nếu số tiền chỉ hiện sau khi mở app ngân hàng, SmartPay không tự ghi. |
| [VPBank · NEOBiz, trang 56](https://www.vpbank.com.vn/-/media/vpbank-latest/cac-thu-khac/hdsd-neobiz-1310.pdf#page=56) | Dùng khoảng trắng giữa các nhóm ba chữ số. Có giao dịch ngoại tệ và màn hình chờ duyệt. | Đọc VND theo nhóm hợp lệ, loại giao dịch chờ duyệt. Không tự quy đổi ngoại tệ. |

## Mẫu mô phỏng cần kiểm tra thêm trên ứng dụng thật

Các mẫu bên dưới dùng để kiểm tra khả năng đọc các kiểu ghi khác nhau. Chưa xác nhận các phiên bản ứng dụng ngân hàng hiện tại gửi nguyên dạng này qua Android.

| Nhóm kiểm thử | Dạng mô phỏng |
| --- | --- |
| MB | GD có dấu, SD, ND trên một dòng, dùng ký tự phân cách dọc |
| BIDV | Phát sinh Có, số dư cuối trên dòng riêng |
| VietinBank | Cụm từ chỉ tài khoản vừa bị trừ và số dư khả dụng |
| Agribank | PS Nợ và SDTK |
| ACB | Cụm từ chỉ tiền được cộng và số dư sau GD |
| Sacombank | Chuyển khoản thành công, VND phía trước số tiền |

Có thể xem hướng dẫn nhận thông báo của [MB](https://www.mbbank.com.vn/tin-tuc/tin-san-pham-dich-vu/quan-ly-bien-dong-so-du-tai-khoan-ca-nhan-hoan-toan-mien-phi-tren-app-mbbank-2021-10-11-17-26-3), [BIDV](https://bidv.com.vn/smartbanking/faq/) và [ACB ONE BIZ](https://acb.com.vn/acbwebsite/files/ACB%20ONE%20BIZ_HD%20Kich%20hoat%20thong%20bao%20app-Dang%20ky%20va%20huy%20SMS%20Banking.pdf#page=1) để chuẩn bị thử nghiệm. Các tài liệu này chỉ xác nhận tính năng thông báo. Chúng không xác nhận cú pháp từng mẫu mô phỏng.

## Kiểm thử và giới hạn

- [BankFormatCompatibilityTest](../app/src/test/java/com/example/smartpay/BankFormatCompatibilityTest.kt) kiểm tra số tiền, chiều thu chi, biên nhận tách dòng, nhiều giao dịch gộp, mã tham chiếu và kết quả khi đọc lại. Các ca âm bao gồm quảng cáo, OTP, chuyển tiền thất bại, số dư âm, ngoại tệ kèm phí VND và dấu trái với nhãn thu chi.
- [NotificationInboxTest](../app/src/androidTest/java/com/example/smartpay/NotificationInboxTest.kt) kiểm tra việc lưu vào SQLite trong ví thử. Bài thử nhiều nguồn có năm giao dịch, tổng thu 370.000 đồng và tổng chi 150.000 đồng. Đọc lại các thông báo và gửi lại một mã với ID thông báo khác phải giữ nguyên tổng. Hai nguồn độc lập cùng dùng một mã không làm mất giao dịch.
- Khi chuyển tiền giữa hai tài khoản của mình, mỗi ngân hàng có thể báo một chiều riêng. Từ bản 1.1, mở **Giao dịch**, chọn một khoản rồi bấm **Ghép chuyển nội bộ**. Kiểm tra khoản đối ứng trước khi xác nhận. Chỉ nhập phí gộp nếu khoản bị trừ đã bao gồm phí. Nếu chỉ có một thông báo, chọn **Sửa giao dịch → Khác → Chuyển nội bộ** hoặc **Nhận nội bộ**.
- Android có thể ẩn nội dung, gộp hoặc thay thế thông báo. Không thể xác nhận tỷ lệ nhận đủ của từng ngân hàng từ các mẫu mô phỏng.

## Thử thêm một ngân hàng

1. Trong **Cá nhân → Ghi tự động từ ngân hàng**, chọn đúng ứng dụng và bật nhận biến động trong app ngân hàng.
2. Khi có giao dịch bình thường, đối chiếu mục **Đã ghi** với lịch sử ngân hàng. Kiểm tra số tiền, chiều thu chi và số lần ghi sau khi bấm **Kiểm tra & khôi phục**.
3. Nếu cần bổ sung mẫu, chỉ giữ các nhãn trường, dấu, khoảng trắng, đơn vị và chỗ xuống dòng. Thay mọi tên, số tài khoản, số tiền, thời gian, mã giao dịch và nội dung riêng bằng dữ liệu giả. Không chia sẻ OTP, mã PIN hoặc ảnh chứa thông tin thật.
4. Bổ sung mẫu đã thay dữ liệu vào bộ kiểm thử và kiểm tra cả trường hợp giao dịch thất bại cùng định dạng. Không nhập dữ liệu giả vào ví chính.
