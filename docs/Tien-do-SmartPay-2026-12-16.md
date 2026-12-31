# SmartPay · Tiến độ sản phẩm ngày 16/12/2026

**Cập nhật 1.5.1** · Trang Ngân sách hiển thị số tiền đã chi trong tháng lớn nhất, phần còn lại hoặc vượt kế hoạch bên dưới thanh tiến độ và tổng hạn mức ở dòng cuối. Đã kiểm tra [chế độ sáng](../output/SmartPay-1.5.1-budget-light.png), [chế độ tối](../output/SmartPay-1.5.1-budget-dark.png) và [trường hợp vượt hạn mức](../output/SmartPay-1.5.1-budget-overrun.png) bằng dữ liệu giả lập. [Bản Android 1.5.1](../output/SmartPay-1.5.1.apk) đã cài cập nhật trên OPPO. 141 bài kiểm thử logic và 18 bài liên quan trên thiết bị đều đạt.

**Cập nhật 1.5.0** · [Màn hình khởi động](../output/SmartPay-1.5.0-guest-splash.png) dẫn đến Trang chủ xem trước ở [chế độ sáng](../output/SmartPay-1.5.0-guest-light.png) hoặc [chế độ tối](../output/SmartPay-1.5.0-guest-dark.png) khi chưa có phiên đăng nhập. Khách có thể cuộn xem và mở biểu mẫu đăng ký. Các chức năng còn lại yêu cầu đăng nhập. [Bản Android 1.5.0](../output/SmartPay-1.5.0.apk) đã cài cập nhật và khởi động trên OPPO. Có 141 bài kiểm thử logic đạt. Trên SmartPay Test, 3 bài về khởi động và truy cập của khách cùng 27 bài liên quan tới tài khoản, ví và thông báo đều đạt. Luồng vào ví dùng phiên giả lập.

**Cập nhật 1.4.0** · [Cá nhân → Chủ đề](../output/SmartPay-1.4.0-dark.png) có ba lựa chọn Sáng, Tối và Theo hệ thống. Lựa chọn lưu trên thiết bị. [Bản Android 1.4.0](../output/SmartPay-1.4.0.apk) đã cập nhật và mở thành công trên OPPO. Có 141/141 bài kiểm thử logic đạt. Lần chạy 100 bài trên SmartPay Test phát hiện một lỗi khi đăng xuất ngay sau khi đổi mật khẩu. Sau khi dành chỗ riêng cho thông báo ở trang Cá nhân, 17/17 bài liên quan chạy lại đều đạt. Ảnh dùng dữ liệu giả lập gồm [Cá nhân sáng](../output/SmartPay-1.4.0-light.png), [Trang chủ tối](../output/SmartPay-1.4.0-home.png) và [Ngân sách tối](../output/SmartPay-1.4.0-budget.png).

**Cập nhật 1.3.2** · Có thể [thêm ngân sách ngay trong kế hoạch](../output/SmartPay-1.3.2-plan-draft.png), sửa nhiều hạn mức rồi lưu một lần. [Trang Ngân sách sau khi lưu](../output/SmartPay-1.3.2-plan-saved.png) hiển thị tổng và các danh mục mới của tháng hiện tại. Hai ảnh dùng dữ liệu giả lập. [Bản Android 1.3.2](../output/SmartPay-1.3.2.apk) đã cài cập nhật và mở thành công trên OPPO. Kết quả riêng của bản này gồm 141/141 bài kiểm thử logic và 24/24 bài kiểm thử liên quan trên SmartPay Test. Các số liệu ở bảng bên dưới thuộc lần đánh giá bản 1.3.1.

**Cập nhật 1.3.1** · Hạn mức là số tiền dự kiến chi. SmartPay cho phép lưu kế hoạch ở mọi mức số dư và tính mức chi theo ngày từ ngân sách còn lại. Phiên bản này bỏ cảnh báo thiếu tiền cho kế hoạch. Cảnh báo ví âm và chỉ báo sử dụng từ 90% hạn mức hoạt động riêng.

**Đã có thể trình diễn toàn bộ hành trình chính của người dùng và quản trị viên.** Bản Android 1.3.1 đã cài cập nhật và khởi động thành công trên OPPO CPH2457. Phù hợp để thử với nhóm nhỏ có đối chiếu dữ liệu. Trước khi phát hành rộng, cần kiểm chứng giao dịch thật, đồng bộ nhiều máy và bản ký phát hành.

So với bảng 2.2 của thuyết minh cũ, cả 11 nhóm chức năng còn giữ lại đều có phần triển khai. F09 về sao lưu thủ công đã được chủ động ẩn khỏi giao diện. Đây là đánh giá mức bao phủ chức năng, chưa phải tỷ lệ hoàn thành kiểm thử hay tỷ lệ sẵn sàng phát hành.

## Sản phẩm hiện có

| Phần | Người dùng làm được gì |
|---|---|
| Tài khoản | Đăng ký, đọc và xác nhận điều khoản, đăng nhập, lấy lại mật khẩu, cập nhật hồ sơ và đổi mật khẩu. Ví mới yêu cầu nhập số dư ban đầu, cho phép 0 đ. |
| Thu chi | Ghi, sửa, xóa, lọc giao dịch. Xác nhận danh mục từ ngân sách tháng, ghép và hủy ghép chuyển nội bộ, ghi phí, hoàn tiền. |
| Ngân hàng | Đọc thông báo từ nguồn được bật, lọc một số dạng quảng cáo và giao dịch lỗi, chống trùng, giữ hàng đợi khi có nhiều thông báo. Giao dịch rõ số tiền và chiều vẫn tính vào tổng khi chưa có danh mục. |
| Ví và ngân sách | Một số dư tổng xuyên tháng cho tiền mặt và tiền ngân hàng. Điều chỉnh có lịch sử, tách khỏi thu chi. Đặt hạn mức theo tháng, tạo danh mục, cảnh báo từ 90%, tổng kết và lập kế hoạch tháng tới. |
| Cảnh báo | Khi ví chuyển sang âm, SmartPay nhắc kiểm tra giao dịch. Người dùng có thể bật tắt cảnh báo, đặt giờ nhắc phân loại riêng và mở danh sách cần xử lý. |
| Học máy và gợi ý | Phân loại ngoại tuyến bằng từ khóa và mô hình TF-IDF kết hợp hồi quy logistic. Học từ lựa chọn đã xác nhận, dự báo chi cuối tháng, dự kiến ngày vượt hạn mức, gợi ý mức chi theo ngày và điều chuyển hạn mức. |
| Dữ liệu và quản trị | SQLite riêng cho từng tài khoản và đồng bộ lên Supabase. Web Admin tra cứu, khóa và mở khóa có lý do, xem nhật ký và kiểm tra dịch vụ. Android theo dõi khóa tài khoản qua Realtime. Khi ngoại tuyến, điện thoại cần kết nối lại để nhận thay đổi. |

Các thay đổi chính từ [báo cáo 15/12](Tien-do-SmartPay-2026-12-15.md) gồm sửa và ghép giao dịch ở bản 1.1, số dư và lịch sử điều chỉnh ở bản 1.2, cảnh báo ngay trên Android ở bản 1.3 và tách kế hoạch khỏi ví ở bản 1.3.1.

## Bằng chứng và giới hạn

| Đã kiểm tra | Kết quả | Giới hạn |
|---|---|---|
| [Logic Android](../app/build/reports/tests/testQaUnitTest/index.html) | 141/141 đạt | Kết quả Gradle bản QA, có dữ liệu mô phỏng. |
| SmartPay Test trên OPPO | 95/95 đạt | Dữ liệu thử tách khỏi bản chính. Đã kiểm tra tăng hạn mức cao hơn số dư, ví âm, thông báo và gợi ý theo ngày. |
| [Web và cơ sở dữ liệu quản trị](../admin-web/tests/) | 7/7 PostgreSQL cục bộ và 6/6 giao diện web | Chạy lại ngày 16/12 bằng PGlite và dịch vụ mô phỏng. Chưa chứng minh toàn bộ luồng trên máy chủ thật. |
| [Android Lint](../app/build/reports/lint-results-debug.html) | 0 lỗi, 25 cảnh báo bản debug và 26 cảnh báo bản QA | Chưa kiểm tra bản ký phát hành. |
| [Nhận thông báo ngân hàng](Thong-bao-ngan-hang.md) | 10 nhóm mẫu, gồm 4 nhóm đối chiếu tài liệu và 6 nhóm mô phỏng | Chưa đo tỷ lệ nhận đúng theo từng ứng dụng ngân hàng trên máy thật. Android có thể không chuyển cho SmartPay thông báo đã bị ẩn hoặc đã mất. |
| [Phân loại chung](../ml/expense-evaluation.html) | 100 mô tả thử, có 46 gợi ý gồm 39 đúng và 7 sai. 54 mẫu được để trống. | Tỷ lệ đúng 84,8% tính riêng trên số gợi ý. Trong 54 mẫu để trống có 38 mẫu có danh mục hợp lệ. Chưa đo gợi ý cá nhân hóa trên người dùng thật. |
| [Dự báo chi tiêu](../app/src/test/java/com/example/smartpay/ForecastReplayTest.kt) | 180 lượt dự báo mô phỏng theo 5 kịch bản, 12 tháng và 3 ngày chốt | Với kịch bản đã trả tiền nhà đầu tháng, dự báo ngày 15 cao hơn thực chi trung bình khoảng 1,56 triệu đồng. Đây là sai số trong kịch bản thử. |

Ảnh trên OPPO dùng dữ liệu giả lập. [Thẻ ví âm](../output/SmartPay-1.3.1-negative.png) · [Thông báo](../output/SmartPay-1.3.1-notice.png) · [Ngân sách](../output/SmartPay-1.3.1-budget.png) · [APK thử nghiệm](../output/SmartPay-1.3.1.apk)

## Thứ tự phát triển đề xuất

### 1. Giúp người dùng đối chiếu giao dịch khi ví âm

**Đã tách kế hoạch khỏi số dư ở bản 1.3.1.** [Ngân sách](../app/src/main/java/com/example/smartpay/data/SpendingLoop.kt) và [Gợi ý chi tiêu](../app/src/main/java/com/example/smartpay/data/BudgetAdvice.kt) cùng tính tổng hạn mức trừ tổng chi tháng. Ví dụ, đặt 1 triệu đồng cho mỗi danh mục trong hai danh mục, chi 1,2 triệu đồng ở danh mục đầu thì kế hoạch tháng còn 800.000 đồng. Hạn mức của danh mục thứ hai vẫn là 1 triệu đồng. Điều chỉnh ví hoặc nhận thu nhập không thay đổi các giá trị này.

Khi ví âm, cần giúp người dùng tìm giao dịch trùng, khoản thu thiếu hoặc chuyển nội bộ chưa ghép. Mở đúng giao dịch liên quan nếu xác định được và để người dùng xác nhận thay đổi. Không tự điều chỉnh ví, hạn mức hay xóa giao dịch.

### 2. Đo chất lượng ghi nhận ngân hàng trên thiết bị thật

- Chọn 2–3 ứng dụng ngân hàng có người dùng thử tự nguyện. Đối chiếu sổ với giao dịch thực tế của chính họ. Chỉ giữ mẫu đã thay thông tin riêng tư.
- Ghi số giao dịch đúng, bỏ sót, ghi trùng, sai số tiền, sai chiều, sai ngày và cảnh báo nhầm theo từng nguồn. Ưu tiên thẻ quốc tế báo hai lần, phí, hoàn tiền, thông báo dồn và điện thoại bị ngắt kết nối.
- Mỗi lỗi đã xác nhận cần có một mẫu kiểm thử chống tái diễn. Công bố kết quả theo số mẫu thực tế từng nguồn.

### 3. Kiểm tra đồng bộ hai điện thoại và vòng đời tài khoản

- Dùng một tài khoản thử trên hai máy. Nhập số dư, thêm và sửa cùng giao dịch khi một máy mất mạng, ghép chuyển có phí, điều chỉnh số dư rồi kết nối lại. Kiểm tra cả trường hợp chuyển từ khoản tạm tính sang khoản đã lưu.
- Hai máy phải khớp số dư, giao dịch, ngân sách và lịch sử điều chỉnh sau đồng bộ. Kiểm tra đăng xuất, đổi người dùng, khóa và mở khóa từ web, nhận email đặt lại mật khẩu thực tế. Lệnh khóa cần có hiệu lực khi máy ngoại tuyến kết nối lại.

### 4. Cải thiện dự báo và học từ người dùng

- Nhận diện khoản định kỳ như tiền nhà và học phí. Tách khoản đã trả khỏi mức chi thường ngày, chỉ dự báo thêm kỳ chưa thanh toán. Đo sai số ngày 7, 15 và 23 trên các tháng chưa dùng để hiệu chỉnh.
- Bổ sung mô tả mua sắm và danh mục tự đặt tên. Theo dõi đồng thời tỷ lệ có gợi ý, tỷ lệ đúng và tỷ lệ người dùng sửa gợi ý. So sánh với mốc 39 đúng trên 46 gợi ý hiện tại.

### 5. Chuẩn bị phát hành và hoàn thiện đồ án

- Kiểm tra APK ký phát hành, nâng cấp giữ dữ liệu, quyền thông báo trên các dòng máy khác nhau và website Admin trên môi trường triển khai. Xác minh lại giới hạn email trước khi mời nhiều người dùng.
- Cập nhật thuyết minh theo phạm vi 4 chương. Đưa kiến trúc, sơ đồ dữ liệu, ảnh phiên bản 1.3, đánh giá AI và giới hạn thử nghiệm vào bản cuối. Chưa xác nhận được bản Word/PDF mới nhất trong thư mục dự án.
- Sau khi đối chiếu ví tổng đáng tin cậy, cân nhắc tách ví tiền mặt và từng tài khoản ngân hàng. Tổng tài sản phải giữ nguyên khi chuyển nội bộ, chỉ giảm theo phí thực trả.
