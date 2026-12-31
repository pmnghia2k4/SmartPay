# SmartPay 1.6.0 · Kiểm tra liên kết chức năng

**Kết luận** — Các phép tính thu, chi và dự báo dùng chung dữ liệu tổng hợp trong những luồng đã kiểm tra. Cần sửa cách chốt số dư ví khi còn khoản tạm tính. Ngoài ra có hai điểm vướng khi phân loại và một tình huống khiến gợi ý ngân sách thay đổi trước khi người dùng xác nhận.

## 1. Cao · Số dư sau điều chỉnh có thể sai

**Bước tái hiện trên OPPO** — Đặt số dư 1.000.000đ. Nhận thông báo gộp trừ 100.000đ thiếu mã tham chiếu. Khi SmartPay chờ kiểm tra, người dùng đối chiếu và nhập lại số dư thực tế 1.000.000đ. Đồng bộ sang ví thử thứ hai rồi chọn bỏ qua thông báo ở ví thứ nhất.

| Thời điểm | Ví thứ nhất | Ví thử thứ hai |
|---|---:|---:|
| Trước thông báo | 1.000.000đ | Chưa đồng bộ |
| Đang chờ kiểm tra | 900.000đ | Chưa đồng bộ |
| Vừa chỉnh lại rồi đồng bộ | 1.000.000đ | 1.100.000đ |
| Sau khi bỏ qua thông báo | 1.100.000đ | 1.100.000đ theo mốc đã nhận |

Tổng chi cuối cùng bằng 0đ. Số dư đáng lẽ vẫn là 1.000.000đ. Chênh lệch 100.000đ nằm trong sổ theo dõi SmartPay, không phát sinh giao dịch ở ngân hàng.

**Nguyên nhân** — Khi chốt số dư, SmartPay lưu cả biến động ròng tạm tính −100.000đ trong mốc điều chỉnh. Nhật ký thông báo chờ chỉ có trên máy nhận. Khi thiết bị khác tính với biến động ròng 0đ, hoặc máy nhận bỏ qua thông báo, chênh lệch 100.000đ được cộng vào mốc vừa nhập.

**Đề xuất** — Tạm chặn lưu điều chỉnh khi có khoản tạm tính ảnh hưởng ví. Cho phép mở ngay danh sách cần xử lý. Kiểm tra điều kiện này lần nữa trong giao dịch SQLite để phòng thông báo mới tới giữa lúc mở và lưu. Giữ nguyên việc tính khoản chưa phân loại đã ghi sổ vào thu chi.

**Tiêu chí kiểm tra lại** — Thử lần lượt bỏ qua, ghi nhận, sửa số tiền và đồng bộ lặp lại. Sau khi chốt số dư, hai ví phải cùng số tiền và việc xử lý lại cùng một thông báo không tạo thêm chênh lệch.

Mã liên quan gồm `WalletModels.kt:103–106`, `WalletBalance.kt:26–33`, `WalletDatabase.kt:166–174`, `WalletSyncStore.kt:51–60` và `SmartPayApp.kt:253–256`.

## 2. Cao · Không thể hoàn tất phân loại của tháng cũ chưa lập ngân sách

Khoản ăn trưa 45.000đ trong tháng trước vẫn vào đúng tổng chi và hiện trong **Cần kiểm tra**. Nếu chỉ tháng này có hạn mức Ăn uống, ứng dụng từ chối dùng hạn mức tháng này cho tháng trước. Quy tắc tách tháng hoạt động đúng.

Điểm vướng nằm ở điều hướng. Thẻ giao dịch tháng cũ thiếu cả nút **Mở ngân sách** và nút xác nhận. Trong tổng kết tháng cũ, người dùng chỉ có thể lập kế hoạch cho tháng hiện tại. Trang chủ cũng bỏ qua khoản đang chờ này khi tìm việc cần làm.

**Đề xuất** — Thêm nút mở kế hoạch đúng tháng của giao dịch. Sau khi người dùng tự tạo hạn mức, quay lại giao dịch đang chờ. Giữ nguyên số tiền, ngày phát sinh, hạn mức các tháng khác và số dư ví.

Mã liên quan gồm `SmartPayApp.kt:490,660,763–786`, `SpendingLoopScreens.kt:68,149–150` và `SpendingLoop.kt:21–25`.

## 3. Trung bình · Số trên thẻ kiểm tra khác danh sách sau khi bấm

Tạo một khoản chi 120.000đ và một khoản hoàn 20.000đ cùng cần phân loại. Chọn bộ lọc **Hoàn tiền**. Thẻ báo 1 giao dịch cần kiểm tra, nhưng bấm vào lại thấy 2 vì bộ lọc **Cần kiểm tra** thay thế bộ lọc loại giao dịch. Tổng chi ròng 100.000đ vẫn đúng.

**Đề xuất** — Giữ loại giao dịch khi mở danh sách cần kiểm tra, hoặc thay nội dung thẻ và số đếm để nói rõ sẽ mở tất cả. Kiểm tra thêm khi lọc theo tháng và danh mục.

Mã liên quan gồm `SmartPayApp.kt:453–459,611–613,641–647` và `SpendingLoop.kt:97–108`.

## 4. Trung bình · Cảnh báo có thể dựa trên danh mục đang chờ

Đặt hạn mức Ăn uống 100.000đ và Học tập 600.000đ. Lưu khoản 95.000đ với gợi ý Ăn uống ở trạng thái chờ. Ứng dụng đưa Ăn uống vào mục cần chú ý trước khi người dùng xác nhận. Khi chuyển khoản này sang Học tập, cảnh báo biến mất. Đây là rủi ro khi ra quyết định, không phải lỗi tính tiền.

| Chỉ số | Chờ kiểm tra | Xác nhận Học tập | Xóa giao dịch |
|---|---:|---:|---:|
| Số dư ví | 905.000đ | 905.000đ | 1.000.000đ |
| Tổng chi | 95.000đ | 95.000đ | 0đ |
| Số khoản dùng để học | 0 | 1 | 0 |

**Đề xuất** — Ưu tiên nút kiểm tra danh mục ở ngay cảnh báo nếu khoản đang chờ là lý do vượt ngưỡng. Vẫn tính toàn bộ tiền chi vào tổng và vẫn yêu cầu người dùng xác nhận trước khi chuyển hạn mức.

Mã liên quan gồm `BudgetAdvice.kt:17–20`, `BudgetAdviceScreen.kt:77–93` và `WalletModels.kt:70–78`.

## Phạm vi và giới hạn

- 154/154 kiểm thử JVM đạt. Trên OPPO CPH2457, 116/117 bài có sẵn đạt, gồm 48/48 bài lưu trữ, đồng bộ và nhận thông báo, 52/53 bài giao diện, cảnh báo và nhắc phân loại, 16/16 bài tài khoản, hồ sơ, giao diện và phiên đăng nhập. Khóa tài khoản và khôi phục mật khẩu dùng dịch vụ giả lập, không gửi thư hay khóa người dùng thật.
- Bài `SmartPayScreenTest.kt:667` tìm nút **Lưu giao dịch** khi màn hình đang hiện **Lưu để kiểm tra**. Đã chạy lại luồng tương đương với thao tác **Dùng gợi ý này** trước khi lưu. Có thể xem tổng kết khoản 50.000đ và lập kế hoạch tháng sau.
- Bảy phép kiểm tra bổ sung trong thư mục `probes` xác nhận luồng trên và tái hiện các tình huống đã nêu. Một số phép kiểm tra đo hiện trạng, vì vậy chạy thành công vẫn có thể cho thấy lỗi sản phẩm.
- Dùng SmartPay Test với dữ liệu giả. Đồng bộ qua hai cơ sở dữ liệu SQLite trên cùng OPPO, sử dụng mã xuất và nhận dữ liệu của SmartPay. Chưa kiểm chứng vòng truyền qua Supabase thật hoặc hai điện thoại vật lý. Không chạy lại kịch bản bảy ngày. Không thay đổi mã ứng dụng hay dữ liệu bản chính.

## Tái hiện trên môi trường QA

Từ thư mục SmartPay, chỉ với điện thoại thử nghiệm đã cài SmartPay Test cùng phiên bản, chạy các lệnh sau. Tệp Gradle chỉ thêm mã đo kiểm vào gói Android Test ở lần build có tham số `-I`.

```powershell
.\gradlew.bat :app:assembleQaAndroidTest -I output/Kiem-tra-lien-ket-1.6.0/audit.gradle --no-configuration-cache --offline
adb install -r -t app/build/outputs/apk/androidTest/qa/app-qa-androidTest.apk
adb shell am instrument -w -e class 'com.example.smartpay.LinkAudit,com.example.smartpay.JourneyAudit' com.example.smartpay.qa.test/com.example.smartpay.SmartPayTestRunner
```
