# SmartPay

Ứng dụng Android Kotlin + Jetpack Compose, giao diện tím theo hướng Montra với chủ đề sáng và tối. SmartPay lưu giao dịch và ngân sách bằng SQLite trên điện thoại, xác thực tài khoản bằng Supabase Auth và đồng bộ theo người dùng sang PostgreSQL.

## SmartPay 1.5.0 · Mở ứng dụng và xem trước Trang chủ

Khi khởi động từ biểu tượng ứng dụng, SmartPay hiển thị màn hình khởi động với biểu tượng ví. Nếu chưa đăng nhập, người dùng có thể cuộn xem Trang chủ ở chế độ **Xem trước**. Số dư, thu nhập, chi tiêu đều là 0 đ. Màn hình khách không mở ví, tạo giao dịch hay xin quyền đọc thông báo.

- Chạm một chức năng để mở **Đăng nhập**. Chọn **Đăng ký** để vào thẳng biểu mẫu tạo tài khoản. Quay lại từ biểu mẫu sẽ trở về trang xem trước.
- Đăng nhập thành công sẽ thay trang xem trước bằng dữ liệu tài khoản. Ví mới vẫn yêu cầu nhập số dư ban đầu. Ví đã có dữ liệu vẫn dùng số dư hiện tại.
- Nếu đã đăng nhập, SmartPay mở ví của tài khoản đó. Khi đăng xuất, bị khóa hoặc hết phiên, ứng dụng đóng ví và mở trang đăng nhập. Các liên kết đặt lại mật khẩu và thông báo vẫn đi theo luồng riêng.

## SmartPay 1.4.0 · Chủ đề

Trong **Cá nhân → Chủ đề**, chạm **Sáng**, **Tối** hoặc **Theo hệ thống**. Giao diện đổi ngay khi chọn. Mặc định SmartPay theo chế độ sáng tối của Android. Chọn Sáng hoặc Tối để giữ giao diện đó khi điện thoại tự chuyển chế độ.

Lựa chọn được lưu riêng trên thiết bị, dùng chung cho màn hình đăng nhập, khôi phục mật khẩu và các tài khoản trên máy. Khi đổi điện thoại, chọn lại chủ đề trên thiết bị mới. Không cần thay đổi cấu trúc dữ liệu hay cấp thêm quyền.

## Tài khoản và đồng bộ

Trong **Cá nhân → Chỉnh sửa hồ sơ**, người dùng có thể đổi tên hiển thị và màu đại diện. SmartPay lưu hai giá trị trong thông tin người dùng của Supabase Auth. Mục **Đổi mật khẩu** yêu cầu xác thực mật khẩu hiện tại trước khi cập nhật.

Trong SQL Editor của project SmartPay, chạy các tệp trong [supabase/migrations](supabase/migrations) theo thứ tự tên tăng dần. Với dự án đã có dữ liệu, áp dụng các bản cập nhật còn thiếu. Tài khoản đăng ký bằng email và mật khẩu. Nếu dự án yêu cầu xác nhận email, người dùng mở liên kết xác nhận rồi trở lại ứng dụng để đăng nhập.

Trên trang đăng ký, người dùng mở **Xem điều khoản sử dụng** và cuộn đến cuối nội dung để mở ô **Tôi đã đọc và đồng ý với Điều khoản sử dụng SmartPay**. Nếu văn bản vừa trọn màn hình, ô được mở khi toàn bộ nội dung hiển thị. Người dùng phải tự đánh dấu để bật nút **Đăng ký**. Đổi email hoặc chuyển sang đăng nhập sẽ đặt lại trạng thái đọc và đồng ý. Yêu cầu tạo tài khoản gửi phiên bản đã chấp nhận trong `user_metadata.terms_version` của Supabase Auth. Khi thay đổi nội dung điều khoản, cập nhật cả hằng `REGISTRATION_TERMS_VERSION`.

Khi cập nhật từ phiên bản cũ, người dùng có thể gắn ví trên máy với tài khoản hoặc mở một ví riêng. Mỗi tài khoản có một ví SQLite và thiết lập nguồn ngân hàng riêng. Trong mục Cá nhân, chạm **Đồng bộ tài khoản** để thử lại. Các thay đổi ngoại tuyến được xếp hàng và được gửi lại khi có mạng. Với hai thay đổi trên cùng một giao dịch hoặc ngân sách, hệ thống giữ phiên bản có thời điểm chỉnh sửa mới hơn theo đồng hồ thiết bị, có định danh phụ để phân xử khi trùng thời điểm.

### Quên mật khẩu

Trên màn hình đăng nhập, chọn **Quên mật khẩu?**, nhập email rồi bấm **Gửi liên kết**. Mở liên kết mới nhất trong thư trên chính điện thoại đã gửi yêu cầu. Nhập mật khẩu mới tối thiểu 8 ký tự, xác nhận và bấm **Lưu mật khẩu mới**. Sau khi thành công, quay lại đăng nhập. Khôi phục mật khẩu không mở khóa tài khoản bị quản trị viên tạm khóa.

Trong Supabase, thêm `smartpay://auth/reset-password` vào **Authentication → URL Configuration → Redirect URLs**. Bản SmartPay Test dùng `smartpay-qa://auth/reset-password` riêng. Mẫu thư **Reset password** cần chứa liên kết `{{ .ConfirmationURL }}`. Nếu chưa cấu hình dịch vụ gửi thư riêng, kiểm tra [giới hạn gửi email mặc định của Supabase](https://supabase.com/docs/guides/auth/auth-smtp) trước khi thử với người dùng ngoài nhóm dự án.

Ứng dụng dùng [PKCE](https://supabase.com/docs/guides/auth/sessions/pkce-flow). Mỗi lần yêu cầu tạo một mã xác minh mới được mã hóa trên thiết bị và chỉ dùng trong tối đa một giờ. Liên kết còn phụ thuộc thời hạn trên máy chủ. Phiên khôi phục chỉ dùng trong bộ nhớ để đặt lại mật khẩu, không mở ví. Không chia sẻ liên kết khôi phục.

### Khóa tài khoản từ SmartPay Admin

Sau khi thiết lập [trang quản trị](admin-web/README.md), chạy [SQL bật Realtime](supabase/migrations/202612150002_realtime_account_status.sql) một lần trong SQL Editor của cùng dự án Supabase. Nếu đã thấy “SmartPay Realtime đã sẵn sàng” thì không cần chạy lại. Bảng `profiles` cho phép mỗi tài khoản đọc trạng thái của chính mình kể cả khi đã khóa. Các bảng giao dịch, ngân sách và số dư đều yêu cầu `is_active` bằng `true`.

Trong **Người dùng**, chọn tài khoản thường, bấm **Khóa tài khoản**, nhập lý do rồi xác nhận. Máy chủ chặn truy cập ví khi giao dịch SQL hoàn tất. Ứng dụng đang kết nối theo dõi thay đổi hồ sơ qua WebSocket, xóa phiên đăng nhập trên máy, dừng đồng bộ và trở về màn hình đăng nhập khi nhận lệnh khóa. Giao dịch và ngân sách trên máy vẫn được giữ lại. Sau khi mở khóa, người đã đăng xuất cần đăng nhập lại.

Ứng dụng kiểm tra thêm khi mở lại, khi có mạng trở lại và sau khi kết nối Realtime. Khi không nhận được kết nối Realtime, ứng dụng đang ở tiền cảnh kiểm tra lại khoảng 2,5 giây sau mỗi lần kiểm tra. Độ trễ thực tế còn phụ thuộc kết nối. Máy hoàn toàn ngoại tuyến vẫn có thể dùng ví cục bộ cho đến khi nhận trạng thái mới. Nếu Android tạm dừng hoặc dừng hẳn tiến trình, ứng dụng kiểm tra lại khi chạy tiếp.

## SmartPay 1.3.2 · Thêm ngân sách trong kế hoạch

1. Mở **Ngân sách → Lập / sửa kế hoạch → Thêm ngân sách**.
2. Nhập tên và hạn mức rồi chọn **Thêm vào kế hoạch**. Danh mục mới xuất hiện ở đầu danh sách. Tổng hạn mức thay đổi ngay, các khoản đang sửa vẫn được giữ. Có thể thêm nhiều danh mục trước khi lưu.
3. Chọn **Lưu kế hoạch** để lưu tất cả thay đổi của tháng đã chọn. Nếu mở từ trang Ngân sách, ứng dụng trở về đầu trang và cập nhật tổng hạn mức, phần còn lại và từng danh mục của tháng hiện tại. Hạn mức dương cũng xuất hiện khi phân loại giao dịch trong tháng đó.

**Hủy** trong biểu mẫu thêm sẽ quay về bản nháp. **Hủy** trong kế hoạch bỏ các thay đổi chưa lưu. Khi lập kế hoạch tháng sau, ngân sách tháng này vẫn giữ nguyên. Nút **Thêm ngân sách** ở trang chính của mục Ngân sách vẫn cho phép lưu ngay một danh mục riêng lẻ.

## SmartPay 1.3.1 · Ngân sách là kế hoạch chi tiêu

Từ bản 1.3.1, **Ngân sách** và **Gợi ý chi tiêu** dùng chung tổng hạn mức tháng trừ tổng chi tháng. Người dùng có thể đặt hạn mức tùy nhu cầu, kể cả khi ví bằng 0 hoặc đang âm. Tạo, sửa, xóa hay điều chuyển hạn mức không làm thay đổi số dư. Nhận thu nhập và điều chỉnh ví cũng không làm tăng ngân sách.

- Khoản chi làm giảm số dư và phần còn lại của kế hoạch. Khoản chưa phân loại vẫn tính vào tổng chi. Mỗi danh mục chỉ hiển thị mức sử dụng của chính nó. Khi đã dùng từ 90% hạn mức, chỉ báo chuyển đỏ.
- Gợi ý mỗi ngày bằng phần còn lại của kế hoạch chia cho số ngày còn lại kể cả hôm nay, tối thiểu 0 đ/ngày. Chẳng hạn, hạn mức 2.000.000 đ, đã chi 1.200.000 đ và còn 10 ngày thì mức theo kế hoạch là 80.000 đ/ngày.
- Trong **Cá nhân → Thông báo**, công tắc **Cảnh báo số dư âm** giữ lựa chọn từ bản 1.3. Khi số dư chuyển sang âm, SmartPay gửi cảnh báo nếu được cấp quyền. Số dư trở về 0 hoặc dương sẽ xóa cảnh báo. Không có cảnh báo do chênh lệch giữa ví và kế hoạch.

Bản cập nhật giữ nguyên dữ liệu và cấu trúc bảng hiện có.

### Cảnh báo số dư âm từ bản 1.3

SmartPay vẫn ghi giao dịch khi số tiền chi vượt số dư, kể cả thông báo hợp lệ từ ngân hàng. Thẻ ví chuyển cam khi về 0 và đỏ khi âm. Màn hình nhập số dư ban đầu và điều chỉnh chỉ nhận số tiền từ 0 đ. Khi ví âm, chạm **Điều chỉnh → Xem giao dịch** để kiểm tra khoản thu còn thiếu, khoản chi trùng hoặc giao dịch chuyển nội bộ chưa ghép.

Cảnh báo số dư âm bật mặc định, độc lập với giờ nhắc phân loại hằng ngày. Cài đặt được lưu riêng cho từng tài khoản trên thiết bị. Thông báo Android ẩn số tiền và chỉ gửi một lần trong mỗi đợt ví âm. Nếu quyền bị chặn, cảnh báo vẫn có trong ứng dụng. Bản 1.3.1 đã bỏ cảnh báo so sánh ví với kế hoạch của bản 1.3.

## SmartPay 1.2 · Số dư trong ví

Áp dụng [SQL số dư ví](supabase/migrations/202612160001_wallet_balances.sql) sau các bản cập nhật trước. Mỗi tài khoản đang hoạt động chỉ đọc và thêm được lịch sử số dư của chính mình. Nâng cấp SQLite từ phiên bản 7 lên 8 giữ nguyên các giao dịch. Định dạng sao lưu 4 bổ sung lịch sử số dư và vẫn đọc được các phiên bản 1–3.

**Lần đầu sử dụng** — Khi ví trên thiết bị trống, SmartPay kiểm tra dữ liệu đồng bộ sau đăng nhập. Ví mới chưa có giao dịch, ngân sách hay lịch sử yêu cầu nhập số dư trước khi vào Trang chủ. Nhập 0 nếu ví đang trống. Khi chuyển sang điện thoại mới, cần có mạng để tải lại ví. Tài khoản cũ có giao dịch hoặc ngân sách sẽ thấy số dư tạm tính từ các giao dịch đã có. Hãy dùng **Điều chỉnh** để xác nhận số tiền thực tế.

**Trang chủ** — Thẻ tím nằm ngay trên tháng. Biểu tượng mắt ẩn hoặc hiện số tiền. Chọn **Điều chỉnh**, nhập tổng số tiền hiện có, xem chênh lệch và chọn **Xác nhận** hoặc **Hủy**. Chọn **Lịch sử điều chỉnh** để xem lại số dư đã nhập. Khi giao dịch mới làm thay đổi số dư trong lúc nhập, cần xem lại chênh lệch trước khi xác nhận.

**Cách tính** — Số dư bằng số tiền ở lần xác nhận gần nhất cộng với thay đổi của tổng thu trừ chi trên toàn bộ lịch sử kể từ lần xác nhận đó. Ví dụ, số dư ban đầu 9.200.000 đ, thu 8.500.000 đ và chi 5.250.000 đ cho số dư 12.450.000 đ. Sang tháng mới, số dư được giữ nguyên. Khi sửa hoặc xóa giao dịch cũ, ví cập nhật phần chênh lệch. Hoàn tiền làm tăng số dư. Chuyển nội bộ chỉ trừ phí. Các khoản chưa xác định danh mục vẫn được tính. Thông báo tạm tính có thể làm số dư trên thiết bị khác biệt tạm thời trước khi giao dịch được ghi và đồng bộ.

Ngày giờ của thiết bị và mã định danh xác định lần điều chỉnh mới nhất khi các máy cùng sửa. Mỗi lần điều chỉnh lưu riêng, không tạo giao dịch và không tính vào ngân sách, thống kê hoặc dự báo.

## Chi tiêu và ngân sách

### SmartPay 1.1 · Sửa và phân loại giao dịch

Trên Supabase, áp dụng [bản cập nhật loại giao dịch](supabase/migrations/202612150003_transaction_types.sql) sau các bản cập nhật trước. Ba cột mới lưu loại giao dịch, mã ghép và phí gộp. Cập nhật các thiết bị dùng chung tài khoản lên 1.1 trước khi đối chiếu số liệu. Bản cũ chỉ hiểu thu và chi. SQLite tự nâng lên phiên bản 7 và giữ các giao dịch cũ ở loại thông thường. Định dạng sao lưu 3 đọc được dữ liệu phiên bản 1 và 2.

- **Giao dịch → chọn một khoản → Sửa giao dịch** để đổi nội dung, số tiền, ngày, loại và danh mục. Sửa giữ nguyên mã giao dịch trong ví, nguồn, khóa chống trùng và cập nhật đúng tháng. Danh mục được lấy từ ngân sách tháng đã chọn.
- **Ghép chuyển nội bộ** để chọn một khoản đối ứng khi tiền chuyển giữa hai tài khoản của mình. SmartPay chỉ đề xuất hai khoản thu, chi thông thường có ngày cách nhau tối đa một ngày và khớp số tiền sau khi trừ phí người dùng đã nhập. Luôn kiểm tra đúng hai khoản trước khi xác nhận. Khi ghép, cả hai vẫn ở lịch sử, phần tiền chuyển được loại khỏi thu chi, ngân sách, dự báo và nhắc phân loại.
- Nếu bên chuyển trừ 1.002.000 đồng, bên nhận được 1.000.000 đồng, nhập 2.000 đồng trong ô phí gộp. SmartPay tính 2.000 đồng vào chi tiêu của ngày chuyển. Nếu ngân hàng báo riêng tiền phí, để trống ô này và đánh dấu giao dịch phí riêng. **Hủy ghép chuyển nội bộ** để khôi phục dữ liệu gốc trước khi sửa hoặc xóa một bên.
- Nếu chỉ theo dõi một bên, chọn **Khác → Chuyển nội bộ** hoặc **Nhận nội bộ** khi nhập hoặc sửa. Muốn ghép sau này, đổi giao dịch về khoản thu hoặc chi thông thường trước.
- **Khác → Hoàn tiền** giảm chi vào tháng nhận hoàn, kể cả khi khoản mua ban đầu thuộc tháng khác. Chọn danh mục của khoản mua nếu cần giảm chi của ngân sách tương ứng. Chi ròng có thể âm nếu số tiền hoàn lớn hơn số đã chi trong tháng. **Khác → Phí ngân hàng** ghi nhận khoản phí riêng.
- Trong **Giao dịch**, vuốt hàng bộ lọc để xem **Nội bộ**, **Hoàn tiền** hoặc **Phí**. Bộ lọc phí gồm những khoản chuyển có phí gộp. Số tiền trên dòng giao dịch vẫn thể hiện số tiền thực đã chuyển, phí được ghi ở dòng phụ.

Khi thông báo có dấu hiệu rõ ràng trong phần thông tin do ngân hàng cung cấp, SmartPay nhận diện một số dạng phí và hoàn tiền. Nếu ngân hàng chỉ gửi số tiền và chiều giao dịch, cần kiểm tra và sửa loại bằng tay. Ứng dụng không tự ghép hai giao dịch chỉ vì cùng số tiền.

### Ghi nhận và lập ngân sách

- Không tạo dữ liệu mẫu. Người dùng tự nhập khoản thu/chi, chọn ngày phát sinh hoặc bật ghi thông báo ngân hàng.
- Ô nhập tiền tự thêm dấu phẩy sau mỗi nhóm ba chữ số, ví dụ `1,250,000`. Có thể dán `1250000`, `1,250,000` hoặc `1.250.000 đ`. SmartPay lưu số nguyên theo đồng, tối đa 12 chữ số. Tổng tiền trên báo cáo vẫn dùng dấu chấm theo định dạng tiếng Việt.
- Hạn mức theo danh mục và tháng; từ 90% chuyển đỏ, phân biệt sắp hết/hết/vượt hạn mức.
- Trong **Ngân sách → Gợi ý chi tiêu**, số tiền còn trong hạn mức được chia cho số ngày còn lại, kể cả hôm nay. Tổng tháng tính cả khoản chi tạm tính và khoản chưa phân loại. Chọn mức muốn chi mỗi ngày để xem đề xuất chuyển hạn mức từ danh mục khác, số tiền còn lại của cả hai mục và phần mục tiêu có thể đáp ứng. Bấm **Áp dụng** để lưu đồng thời hai hạn mức trên máy. Tính năng chạy ngoại tuyến.
- Trang Ngân sách có hai ô thao tác riêng cho lập/sửa kế hoạch tháng này và tổng kết/lập kế hoạch tháng sau: nền tím nhạt, bo góc, biểu tượng và mũi tên; bấm được toàn bộ ô.
- Tổng thu/chi theo tháng, biểu đồ 7 ngày, lịch sử giao dịch, lọc thu/chi/cần kiểm tra và sửa danh mục.
- **Giao dịch → Cần kiểm tra** chỉ cho chọn các danh mục có hạn mức lớn hơn 0 đ trong ngân sách của tháng phát sinh giao dịch, kể cả ngân sách tự đặt tên. Những mục chỉ xuất hiện trong mẫu lập kế hoạch, mục Khác và mục đã bỏ hạn mức đều không được đưa vào danh sách. Quy tắc này cũng áp dụng khi sửa giao dịch, nhập tay, kiểm tra thông báo và nhận gợi ý AI.
- Nếu chưa có danh mục đủ điều kiện, SmartPay vẫn cộng khoản chi vào tổng và giữ trong danh sách cần kiểm tra. Với giao dịch tháng hiện tại, chọn **Mở ngân sách** để tạo ngân sách hoặc đặt hạn mức. Giao dịch đã xác nhận trước đó vẫn giữ danh mục cũ trong lịch sử.
- Khoản chưa xác định/xác nhận danh mục vẫn tính đủ vào tổng thu/chi. Khoản thông báo đang chờ lưu hoặc chờ xác nhận, đã đọc được số tiền và chiều thu/chi, được đưa vào **tổng tạm tính** trên Trang chủ, biểu đồ, ngân sách và tổng kết tháng. Nhãn “Đã gồm N khoản tạm tính” mở màn hình kiểm tra ghi nhận.
- Khi xác nhận, dữ liệu chính thức thay khoản tạm tính; sửa tiền/thu/chi/ngày sẽ cập nhật đúng kỳ, bỏ qua sẽ loại khỏi tổng. Không cộng lại khóa giao dịch đã lưu/xóa, hoặc cùng mã ngân hàng đã ghi. Khoản chưa đọc được số tiền/chiều thu chi phải nhập bổ sung mới tính được. Các mục thiếu mã giao dịch còn nghi ngờ có thể làm tổng tạm tính cao hơn thực tế cho đến khi đối chiếu và bỏ qua bản thừa.

## Học từ lựa chọn của người dùng và dự báo chi tiêu

### Gợi ý danh mục theo từng ví

- Trong **Ghi thu / chi**, nhập nội dung khoản chi. SmartPay ưu tiên các lựa chọn trước đây trong ví và hiển thị số khoản tương tự đã xác nhận. Chọn lại danh mục bất cứ lúc nào trước khi lưu.
- Lịch sử học gồm khoản nhập tay có mô tả cụ thể đã được chọn danh mục và khoản ngân hàng có thông tin nhận diện đã được xác nhận. Khoản thu, khoản chờ kiểm tra, khoản chưa phân loại và danh mục Khác không được dùng để học. Sửa hoặc xóa giao dịch sẽ thay đổi gợi ý cho lần sau.
- Với mô tả khớp sau chuẩn hóa, ứng dụng xét tối đa 8 khoản gần nhất, ưu tiên khoản mới. Danh mục được chọn phải đạt ít nhất 70% trọng số và trùng với lựa chọn gần nhất. Với mô tả nhập tay gần giống, ứng dụng so sánh các từ chung theo độ tương đồng Jaccard, xét tối đa 5 mẫu gần nhất về nội dung và cần ít nhất 2 mẫu đồng thuận. Khi thiếu bằng chứng, SmartPay chỉ dùng gợi ý từ bộ phân loại chung nếu danh mục đó có hạn mức trong tháng giao dịch.
- Với thông báo mới, SmartPay chỉ giữ mã băm của phần mô tả đã chuẩn hóa để tìm lần chi giống nhau. Mã này nằm trên thiết bị và không được gửi lên Supabase. Giao dịch ngân hàng cũ chỉ có tên ngân hàng vẫn được tính vào tổng chi và dự báo, nhưng không dùng để suy đoán danh mục.

### Dự báo cuối tháng

- Mở **Ngân sách → Gợi ý chi tiêu → Dự báo cuối tháng** hoặc **Trang chủ → Theo dõi ngân sách → Xem phân tích**. Chọn **Cách tính dự báo** để xem lịch sử và phương pháp được sử dụng.
- Cần ít nhất 3 ngày có phát sinh chi trong 56 ngày gần nhất. Tổng dự báo bằng chi thực tế của tháng đến hôm nay, kể cả khoản chưa phân loại và khoản tạm tính đã loại trùng, cộng ước tính từ ngày mai đến hết tháng. Ngày cuối tháng chỉ hiển thị tổng đã ghi nhận.
- Mức bình quân có trọng số ưu tiên ngày gần đây. Trọng số giảm một nửa sau mỗi 14 ngày. Khi có ít nhất 28 ngày theo dõi và 7 ngày có chi, SmartPay thử dự đoán từng ngày trong 14 ngày gần nhất chỉ bằng dữ liệu trước ngày đó. Ứng dụng chọn mô hình theo thứ trong tuần khi tổng sai số tuyệt đối giảm ít nhất 10%.
- Ngày không ghi nhận khoản chi được tính là 0 đồng. Thiếu giao dịch hoặc có khoản chi bất thường có thể làm dự báo lệch. Cảnh báo vượt hạn mức chỉ là ước tính và không tự thay đổi ngân sách.

## Chu trình sử dụng

**Lập ngân sách → Ghi thu/chi → Kiểm tra → Tổng kết → Điều chỉnh / lập kế hoạch tháng sau → Tiếp tục ghi nhận.**

1. **Trang chủ:** thẻ gợi ý theo dữ liệu thực tế. Ưu tiên thông báo còn chờ/cần kiểm tra hoặc kết nối từng gián đoạn; tiếp theo là xác nhận danh mục, lập ngân sách, ghi giao dịch và xem tổng kết. Các nút ghi tay, tổng kết và thiết lập thông báo vẫn luôn truy cập được; quyền ngân hàng là tùy chọn. Giao diện đã bỏ dòng liệt kê vòng lặp và các đoạn hướng dẫn lặp; sơ đồ ở trên chỉ dùng trong tài liệu.
2. **Lập ngân sách tháng này:** nhập hạn mức cho từng danh mục, xem tổng rồi lưu. Toàn bộ kế hoạch của một tháng được ghi trong cùng transaction; biểu mẫu giữ nội dung khi lưu lỗi. Để trống/0 là không đặt hạn mức.
3. **Ghi thu / chi:** nút `+` cho chọn khoản thu/chi, nội dung, số tiền, ngày `dd/MM/yyyy` và danh mục chi. Chỉ ghi ngày đã phát sinh, từ năm 1900 đến hôm nay. Sau khi lưu thành công, về Trang chủ với dữ liệu cập nhật và nút mở tổng kết của đúng tháng giao dịch. Khi đang lưu, nút gửi bị khóa; cùng một yêu cầu được chống ghi trùng bằng khóa riêng.
4. **Kiểm tra:** mục thông báo dẫn đến màn hình ghi nhận; mục danh mục dẫn thẳng tới lịch sử đã lọc Cần kiểm tra. Trong Giao dịch, bấm thẻ “N giao dịch cần kiểm tra danh mục” để lọc những khoản cần phân loại trong phạm vi đang xem. Chọn danh mục và bấm Xác nhận ngay trên từng thẻ; danh mục gợi ý được điền trước, khoản chưa rõ phải chọn một danh mục. Khi lưu thành công, khoản đó rời danh sách, số cần kiểm tra giảm và ngân sách cập nhật; tổng thu/chi không đổi. Khi kiểm tra hết, có nút xem tất cả giao dịch hoặc tiếp tục tổng kết.
5. **Tổng kết tháng:** xem thu, chi, chênh lệch, các danh mục và hạn mức đúng tháng; chuyển giữa tháng hiện tại và các tháng trước. Khoản chi từng danh mục dẫn đến lịch sử đã lọc theo tháng/danh mục. Cảnh báo dữ liệu chờ xác nhận/gián đoạn vẫn hiển thị; tổng kết không phải chứng nhận đã đối soát đủ ngân hàng.
6. **Kế hoạch tiếp theo:** từ tổng kết, lập/sửa ngân sách tháng hiện tại hoặc tháng kế tiếp. Biểu mẫu ưu tiên các hạn mức đã có của tháng đích, kể cả mức 0; danh mục chưa có lấy mức của tháng đang tổng kết làm giá trị điền trước để người dùng xem và xác nhận. Lưu kế hoạch không sửa ngân sách tháng khác. Có nút Tiếp tục ghi thu / chi để quay lại chu trình ngay.

Khi đổi ngày/tháng, ứng dụng làm mới lịch và ngân sách khi mở lại hoặc trong tối đa khoảng một phút nếu tiến trình vẫn đang chạy. Ngân sách đã chuẩn bị cho tháng kế tiếp tự trở thành ngân sách hiện tại khi lịch chuyển tháng; các giao dịch và hạn mức cũ vẫn giữ để xem lại. Màn hình tổng kết không khóa sổ tháng cũ, nên khoản bổ sung sau đó vẫn cập nhật số liệu.

## Nhắc phân loại trong ngày và cuối tháng · 1.7.2

Trong **Cá nhân**, gạt công tắc bên phải dòng **Thông báo** để bật hoặc tắt lời nhắc phân loại giao dịch. Chạm vào tên **Thông báo** để chọn **Giờ nhắc** hoặc kiểm tra quyền gửi thông báo. Cài đặt ban đầu là tắt, giờ gợi ý là 20:00. Tắt rồi bật lại vẫn giữ giờ đã chọn. Giờ và trạng thái bật tắt được lưu riêng theo tài khoản trên thiết bị. Quyền gửi lời nhắc độc lập với quyền đọc thông báo ngân hàng.

Đến giờ hẹn, SmartPay kiểm tra các giao dịch đã lưu còn **Cần kiểm tra**, gồm khoản chi chờ xác nhận và khoản hoàn chưa có danh mục. Ngày thường chỉ tính giao dịch hôm nay. Ngày cuối tháng, lời nhắc dùng số giao dịch còn chờ từ ngày 1 đến hết ngày đó, kể cả khi hôm nay không có giao dịch mới. Nếu đã xử lý hết, ứng dụng bỏ qua lần nhắc. Mỗi tài khoản nhận tối đa một lời nhắc phân loại mỗi ngày trên máy, kể cả khi đổi giờ hoặc tắt rồi bật lại.

Chạm vào thông báo cuối tháng để mở danh sách chờ của đúng tháng. Nếu thông báo vẫn còn vào sáng ngày 1, đường dẫn vẫn mở tháng vừa kết thúc. Khi người dùng phân loại bớt, số đếm trên thông báo cuối tháng được cập nhật im lặng. Ứng dụng gỡ thông báo khi đã xử lý hết.

Trang chủ nhắc những tháng đã qua còn giao dịch cần phân loại, kể cả khi không bật thông báo Android. Từ **Kiểm tra danh mục**, chọn **Mở ngân sách** nếu tháng đó chưa có hạn mức. Đặt ít nhất một hạn mức dương hoặc thêm ngân sách tự đặt tên, rồi chọn **Lưu kế hoạch** để quay lại giao dịch. SmartPay giữ nguyên ngày, số tiền và kế hoạch của các tháng khác.

Lịch dùng giờ địa phương của điện thoại. Nếu giờ đã chọn đã qua, lần hẹn tiếp theo là ngày mai. Trên thiết bị giới hạn báo thức chính xác, Android có thể gửi trễ. Chọn **Cho phép nhắc đúng giờ** trong hộp thoại nếu muốn cấp quyền này. Khi đăng xuất hoặc bị khóa tài khoản, ứng dụng hủy lịch và gỡ lời nhắc của ví đó. Đăng nhập lại sẽ khôi phục lịch đã lưu.

## Nhận nhiều thông báo và tránh thiếu giao dịch

Xem [đối chiếu các dạng thông báo ngân hàng](docs/Thong-bao-ngan-hang.md) để biết những trường đã kiểm tra theo tài liệu công khai, mẫu mô phỏng và cách thử với ngân hàng mới. SmartPay đọc các nguồn được người dùng chọn, hỗ trợ số VND tách hàng nghìn bằng khoảng trắng và tách trường phát sinh khỏi số dư khả dụng.

Luồng mới: thông báo được Android chuyển tới → lọc nguồn/quyền theo lựa chọn → tách các mục → nhận diện → ghi nhật ký SQLite → WorkManager xử lý theo lô → giao dịch hoặc mục cần kiểm tra.

- Mỗi mục được lưu bền vững trong nhật ký trước khi chuyển thành giao dịch. Hàng đợi đã commit được giữ khi tiến trình đóng; xử lý tiếp khi worker/app chạy lại.
- WorkManager xử lý từng lô tối đa 100 mục, tự thử lại với thời gian chờ tăng dần khi lỗi. Ghi giao dịch và đổi trạng thái nhật ký trong cùng transaction; lỗi giữa chừng sẽ rollback để không ghi nửa vời hoặc cộng trùng.
- Một đợt thông báo được gom lịch xử lý, giao diện cập nhật theo đợt để tránh tải lại toàn bộ danh sách sau mỗi callback.
- Đọc InboxStyle/TextLines, MessagingStyle và văn bản nhiều dòng khi nhận diện được từng giao dịch. Thông báo gộp có mã giao dịch được xử lý; mục thiếu mã cần kiểm tra để tránh cộng cả bản tổng hợp lẫn bản riêng.
- Chống trùng bằng mã giao dịch và khóa sự kiện. Khi ngân hàng dùng lại thông báo mà không đủ thông tin để phân biệt cập nhật với khoản mới, mục đó vào Cần kiểm tra. Cùng mã nhưng khác số tiền/chiều thu chi cũng cần kiểm tra.
- Với thanh toán thẻ, SmartPay đối chiếu cả mã tham chiếu RRN. Hai thông báo khác nhau từ cùng ứng dụng, cùng số tiền chi VND trong 10 phút và có dấu hiệu giao dịch thẻ sẽ được giữ để đối chiếu nếu thiếu mã chung. Khoản nghi trùng chưa cộng vào tổng. Người dùng có thể bỏ qua hoặc xác nhận đây là một khoản chi riêng.
- Nhấn **Đã ghi** trong trang thông báo để xem số tiền từ giao dịch trong ví. **Cần kiểm tra** chỉ liệt kê và đếm các mục đã có số tiền VND từ thông báo hoặc từ giao dịch liên quan trong ví. Với thông báo ngoại tệ có mã tham chiếu, SmartPay chờ giao dịch VND cùng mã để đối chiếu.
- Khi listener kết nối lại, tự đọc các thông báo còn hiện trên điện thoại, lọc đúng nguồn và thời điểm bắt đầu bật. Bấm Kiểm tra & khôi phục để làm lại thủ công. Không sửa mốc bắt đầu nếu bật lại một tính năng vốn đang bật.
- Nguồn mới chọn có mốc thời gian riêng, không tự quét giao dịch trước khi người dùng chọn nguồn đó. Tắt tính năng dừng nhận và tạm dừng hàng đợi; bỏ chọn nguồn cũng tạm dừng các mục của nguồn ấy.
- Theo dõi đã tiếp nhận, đã ghi, chờ lưu, cần kiểm tra, trùng, bỏ qua và số khoản ghi khi khôi phục. Một thông báo có thể chứa nhiều mục. Các bộ đếm chỉ phản ánh nhật ký từ phiên bản có tính năng này, không phải tổng lịch sử ngân hàng.
- Có cảnh báo gián đoạn/lỗi ghi, nút Thử lưu lại, xác nhận mục chưa rõ và Bổ sung giao dịch thiếu (cả thu/chi, chọn ngày). Chỉ bổ sung sau khi đối chiếu lịch sử ngân hàng.
- Nâng database từ v1 lên v2 bằng migration bổ sung bảng/chỉ mục; giữ giao dịch, ngân sách và khóa sự kiện đã xóa.

## Cách sử dụng

1. Cài/chạy bản mới. Vào Cá nhân → Ghi tự động từ ngân hàng.
2. Bật **Ghi tự động**, chọn ứng dụng ngân hàng, đọc thông tin và xác nhận. Cấp quyền truy cập thông báo nếu Android yêu cầu. Để sửa danh sách nguồn sau này, nhấn **Ứng dụng ngân hàng**.
3. Bật thông báo biến động số dư trong app ngân hàng. Kiểm tra SmartPay hiển thị đang kết nối.
4. Nếu nghi thiếu giao dịch, giữ thông báo trên thanh thông báo rồi mở **Chi tiết ghi nhận → Kiểm tra & khôi phục**. Số mục chờ lưu và cần kiểm tra hiển thị ngay trên trang.
5. Nếu lỗi bộ nhớ: giải phóng dung lượng, bấm Thử lưu lại. Nếu thông báo chưa kịp vào nhật ký, dùng Kiểm tra & khôi phục khi thông báo vẫn còn.
6. Đối chiếu lịch sử ngân hàng. Chỉ bấm Ghi khoản này/Bổ sung giao dịch thiếu khi chắc khoản đó chưa có; mục đã có có thể đánh dấu không cần ghi.
7. Khi đã đối chiếu xong khoảng gián đoạn, bấm Tôi đã đối chiếu lịch sử ngân hàng để đóng cảnh báo.

## Giới hạn cần hiểu đúng

Không có cam kết ghi đủ 100% giao dịch chỉ từ notification. NotificationListenerService không cung cấp lịch sử đầy đủ của ngân hàng. Thông báo không được Android gửi, bị xóa/thay thế trước khi đọc lại, nội dung bị ẩn, hoặc callback bị mất trước lần commit đầu tiên có thể không khôi phục được. Số thông báo SmartPay chưa từng nhận cũng không thể tự xác định chính xác. Không được coi bộ đếm đã tiếp nhận là chứng cứ đối soát đủ.

Force-stop, thu hồi quyền, hạn chế chạy nền hoặc khóa hồ sơ có thể ngắt listener. App thử kết nối lại khi có quyền, nhưng vẫn cần người dùng kiểm tra cài đặt thiết bị. Khôi phục chỉ đọc thông báo đang còn hiển thị từ lúc nguồn được bật; không đọc SMS, lịch sử notification đã xóa hay lịch sử tài khoản ngân hàng.

Parser dùng quy tắc để nhận diện giao dịch VND. Với khoản chi, SmartPay gợi ý danh mục bằng từ khóa và mô hình TF-IDF kết hợp hồi quy logistic chạy ngay trên điện thoại. Khi nhập tay, người dùng có thể chọn lại gợi ý trước khi lưu. Các khoản có số tiền VND nhưng nghi trùng có thể cần kiểm tra. Thông báo trống hoặc chưa rõ số tiền và thiếu mã để đối chiếu sẽ được bỏ qua, kể cả khi quét lại. OTP, quảng bá và giao dịch chưa hoàn tất cũng được bỏ qua.

### Phân loại chi tiêu ngoại tuyến từ bản 1.6.0

Mô hình dùng 1.065 ví dụ tự soạn trong `ml/expense_examples.tsv`. TF-IDF biểu diễn các cụm 3–5 ký tự, từ đầy đủ và cặp từ liền nhau. Hồi quy logistic dự đoán 4 danh mục mặc định, 8 nhóm có thể ghép với ngân sách tự đặt tên hoặc nhãn chưa xác định. Mô hình cần ít nhất một từ có ý nghĩa trong từ điển, 5 đặc trưng khác nhau, tỷ lệ khớp tối thiểu 45% và điểm dự đoán từ 0,70. Các điều kiện này áp dụng cho bước học máy sau khi xét ngữ cảnh và từ khóa.

Với giao dịch nhập tay và thông báo ngân hàng, SmartPay ưu tiên lựa chọn cá nhân đã xác nhận. Ứng dụng tìm tên ngân sách trong mô tả và nhận diện các nhóm Học tập, Y tế, Giải trí, Du lịch, Thể thao, Điện thoại, Thú cưng và Quà tặng. Ví dụ khoản khám nha khoa có thể ghép với ngân sách “Sức khỏe”. Chỉ các ngân sách có hạn mức dương của tháng phát sinh mới được dùng. Nếu có nhiều lựa chọn tương đương mà mô tả không chỉ rõ, người dùng tự chọn. Mô hình không tự tạo ngân sách.

Khi nhập tay, bấm **Dùng gợi ý này** hoặc chọn danh mục rồi lưu để xác nhận. **Lưu để kiểm tra** ghi số tiền và giữ cờ `review` cho tới khi người dùng xác nhận. Sửa số tiền riêng lẻ không xác nhận danh mục đang chờ. Cờ này có sẵn trong dữ liệu đồng bộ. Các khoản cũ được giữ nguyên vì bản cũ chưa phân biệt việc chọn danh mục với lưu luôn gợi ý.

Trên 100 mô tả kiểm tra hồi quy, bản 1.5.4 có 63 gợi ý đúng, 3 sai. Bản 1.6.0 có 63 gợi ý đúng, 0 sai và bỏ trống 37 mô tả. Trong 60 mẫu mới có bật tám ngân sách tự tạo, ứng dụng nhận diện đúng 42/48 khoản có danh mục, bỏ sót 6 và để trống đúng 12 trường hợp mơ hồ. Các bộ tự soạn này chưa đại diện cho giao dịch thực tế.

Để tái tạo kết quả với scikit-learn 1.9.1 và JDK của Android Studio, chạy theo thứ tự sau.

```powershell
.\.venv\Scripts\python.exe ml/train_expense_model.py --validate
.\gradlew.bat :app:testQaUnitTest --offline
.\.venv\Scripts\python.exe ml/report_expense_evaluation.py
```

Lệnh đầu kiểm tra chéo 5 phần trên tập huấn luyện rồi xuất mô hình. Hai lệnh sau đo bộ phân loại Kotlin trên dữ liệu riêng và tạo [báo cáo từng mẫu](ml/expense-evaluation.html). Mốc so sánh trong `ml/expense-baseline-1.5.4.json` được đo trước khi thay đổi mô hình và quy tắc. Phép thử thông báo dùng lại từng mô tả trong mẫu VIETQR để kiểm tra ảnh hưởng của các trường bổ sung.

## Dữ liệu và quyền riêng tư

SmartPay đồng bộ các giao dịch đã ghi và ngân sách của chủ tài khoản. Nhật ký xử lý thông báo và các mục tạm tính đang đối chiếu nằm trên điện thoại. Ứng dụng bỏ qua OTP và không lưu nguyên văn thông báo. Gỡ ứng dụng hoặc xóa dữ liệu sẽ làm mất những thay đổi chưa đồng bộ trên thiết bị.

## Sao lưu và khôi phục

**Cập nhật 18/11/2026:** mục **Sao lưu dữ liệu** và khung **Lưu trên điện thoại** đã được bỏ khỏi màn hình Cá nhân để chuẩn bị luồng tài khoản theo yêu cầu. Phần lưu trữ hiện tại vẫn hoạt động và dữ liệu đã lưu không bị xóa. Đăng nhập/đăng ký chưa được triển khai trong thay đổi này.

Mã xử lý sao lưu còn trong dự án để có thể tái sử dụng. Các bước dưới đây mô tả luồng sao lưu trước khi bỏ mục này khỏi giao diện:

1. Bấm **Chọn nơi lưu bản sao**. Android mở trình chọn nơi lưu; tệp được đặt tên `SmartPay-yyyyMMdd-HHmmss.json`. Sau thông báo tạo thành công, giữ tệp ở nơi bạn có thể truy cập khi đổi máy.
2. Bản sao gồm giao dịch thu/chi, ngân sách tất cả các tháng, nhật ký thông báo với trạng thái chờ/cần kiểm tra/đã ghi, khóa chống trùng và khóa những giao dịch đã xóa. Không chứa quyền Android hoặc cấu hình bật ghi tự động.
3. Trên ví trống, tắt ghi tự động rồi bấm **Chọn tệp sao lưu**. Xem thời điểm tạo, số giao dịch, hạn mức và mục nhật ký. Đánh dấu xác nhận rồi bấm **Khôi phục bản sao này**.
4. Sau khi khôi phục, vào **Ghi tự động từ ngân hàng** để chọn nguồn, cấp quyền và bật lại nếu cần. Các mục chờ đã khôi phục chỉ được xử lý khi nguồn tương ứng được bật.

Phiên bản này chỉ khôi phục vào ví trống, chưa hỗ trợ gộp với dữ liệu có sẵn. App kiểm tra lại điều kiện ngay khi nhập để tránh ghi đè hoặc cộng trùng; không có thao tác tự xóa ví để khôi phục. Toàn bộ lần nhập dùng một transaction SQLite: lỗi giữa chừng sẽ rollback. Tệp được đọc vào bộ nhớ và kiểm tra trước khi xem trước; xác nhận dùng chính nội dung đã xem, không đọc lại một tệp có thể đã thay đổi.

Giới hạn 16 MB và 50.000 bản ghi tổng cộng trên bốn bảng. Có kiểm tra phiên bản, checksum SHA-256, kiểu dữ liệu, ngày tháng, số tiền, danh mục và khóa trùng. Checksum giúp phát hiện tệp hỏng, không phải chữ ký xác thực hay mã hóa. Tệp chứa dữ liệu tài chính **chưa mã hóa**; không chia sẻ công khai. Nơi lưu do bạn chọn có thể là bộ nhớ máy hoặc nhà cung cấp cloud; nhà cung cấp đó có thể đồng bộ tệp theo cài đặt của bạn.

Tính năng dùng [Storage Access Framework của Android](https://developer.android.com/training/data-storage/shared/documents-files), không xin quyền đọc toàn bộ bộ nhớ. Sao lưu không phục hồi dữ liệu đã mất trước khi tạo tệp, cũng không lấy lịch sử ngân hàng ngoài dữ liệu SmartPay đã nhận.

## Tệp chính

- notifications/BankNotificationListener.kt: nhận callback, đọc các kiểu thông báo, đọc lại active notifications và kết nối lại.
- notifications/NotificationIntake.kt: tách mục và chuẩn bị dữ liệu tối thiểu cho nhật ký.
- notifications/BankNotificationParser.kt: nhận diện số tiền/chiều VND, gợi ý danh mục, khóa chống trùng.
- notifications/ImportWorker.kt: công việc bền vững và retry.
- data/NotificationInbox.kt: nhật ký, xử lý nguyên tử, thống kê, giải quyết mục chưa rõ.
- `data/WalletDatabase.kt` quản lý SQLite phiên bản 7 và nâng cấp dữ liệu cũ.
- `data/TransactionChanges.kt` xử lý sửa, kiểm tra cặp, ghép và hủy ghép trong giao dịch SQLite.
- data/WalletRepository.kt: hàng đợi tuần tự, gom lịch worker, cấu hình nguồn và trạng thái giao diện.
- ui/NotificationSettingsScreen.kt, ui/ImportHealthCard.kt: theo dõi ghi nhận, khôi phục và đối chiếu.
- data/WalletBackup.kt: định dạng sao lưu, kiểm tra dữ liệu và khôi phục nguyên tử.
- ui/BackupScreen.kt, ui/BackupViewModel.kt: chọn tệp, xem trước, xác nhận và kết quả sao lưu/khôi phục.

## Build và kiểm thử

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat :app:testQaUnitTest :app:assembleDebug :app:lintDebug :app:lintQa
# Chỉ build các APK kiểm thử, không kết nối/cài lên điện thoại:
.\gradlew.bat :app:assembleQa :app:assembleQaAndroidTest
# Khi có thiết bị dành cho kiểm thử:
.\gradlew.bat :app:connectedQaAndroidTest
```

Build `qa` có tên **SmartPay Test**, package `com.example.smartpay.qa`, khác bản sử dụng `com.example.smartpay`. Instrumentation chạy trong package riêng này và dùng DB/prefs riêng. AGP được cấu hình `android.injected.androidTest.leaveApksInstalledAfterRun=true`; không tự gỡ APK không tương thích. Cờ giữ APK đã được kiểm tra trong mã nguồn AGP 9.3.3 đang dùng. Không chạy instrumentation với package sử dụng hằng ngày.

Trước khi tách `qa`, lần chạy kiểm thử trên thiết bị đã gỡ bản SmartPay sau khi hoàn tất; app đã được cài lại nhưng dữ liệu cục bộ có trước đó có thể đã mất. Việc dùng DB riêng trong test không ngăn tác động của bước gỡ package. Bản `qa` giải quyết việc dùng chung package này; không khẳng định khôi phục được dữ liệu đã mất.

Bộ kiểm thử bao gồm 1.000 khoản liên tiếp, replay, nhóm + thông báo con, mở lại DB, lỗi giữa transaction, dùng lại ID, thay đổi tiền trên cùng mã, migration v1 → v2, lọc nguồn và xác nhận trên giao diện. Các bài mới kiểm tra tệp sao lưu hỏng/quá lớn/không hợp lệ, giữ ngân sách nhiều tháng, giữ khóa chống trùng sau khôi phục, từ chối nhập vào ví có dữ liệu và rollback khi nhập lỗi. Việc phát thông báo thật từ app ngân hàng và hạn chế riêng của từng điện thoại vẫn cần kiểm tra thực tế sau khi người dùng cấp quyền.

Để kiểm tra lịch nhắc theo đồng hồ thật, cài hai APK kiểm thử, cấp quyền gửi thông báo cho **SmartPay Test** rồi chạy lệnh dưới đây. Bài thử dùng ví tạm, đặt lịch vào đầu phút kế tiếp cách hiện tại ít nhất 10 giây và chờ tối đa 130 giây. Nếu ứng dụng chưa có quyền gửi thông báo, bài thử gửi thật sẽ được bỏ qua. Khi chạy bộ kiểm thử thông thường, bài thử phát sự kiện hẹn giờ ngay để kiểm tra trình nhận và thông báo thật.

```powershell
adb shell am instrument -w -e waitForClock true -e class 'com.example.smartpay.ReminderDeviceTest#postsOnceOpensOnlyTodayAndWithdrawsAfterReview' com.example.smartpay.qa.test/com.example.smartpay.SmartPayTestRunner
```

APK: app/build/outputs/apk/debug/app-debug.apk.

APK kiểm thử riêng: app/build/outputs/apk/qa/app-qa.apk. Không dùng bản này để lưu dữ liệu cá nhân hằng ngày.

Tài liệu nền tảng: [NotificationListenerService và active notifications](https://developer.android.com/reference/android/service/notification/NotificationListenerService), [WorkManager](https://developer.android.com/jetpack/androidx/releases/work), [quản lý unique work](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/manage-work).

## Kiểm thử cá nhân hóa và dự báo ngày 15/12/2026

- Đạt 103/103 kiểm thử đơn vị và 60/60 kiểm thử Android trên OPPO CPH2457 với ứng dụng SmartPay Test. Android Lint báo 0 lỗi và 24 cảnh báo. Bản chính đã được cập nhật và mở thành công.
- Kiểm tra trên ví thử gồm nâng cấp dữ liệu cũ, ghi nhớ danh mục sau khi mở lại, loại bỏ mẫu đã xóa và xác nhận mã băm học từ thông báo không xuất hiện trong dữ liệu đồng bộ.
- Với 15 ngày đầu tháng 12 chi mỗi ngày 100.000 đ và tổng hạn mức 2.000.000 đ, màn hình dự báo hiển thị tổng chi 3.100.000 đ, có thể vượt hạn mức từ ngày 21. Đây là dữ liệu giả lập để kiểm tra phép tính. Độ chính xác trên lịch sử thực tế cần được đối chiếu với tổng kết cuối từng tháng.

## Kết quả kiểm tra ngày 02/11/2026

Build APK và Android Lint hoàn tất, không có lỗi chặn build. 33 unit test và 16 instrumentation test đạt trên OPPO CPH2457 / Android 14. Bộ kiểm thử bao gồm 1.000 giao dịch giả lập, tiếp nhận 250 thông báo qua repository, replay, mở lại hàng đợi, rollback khi ghi lỗi, migration giữ dữ liệu cũ và thao tác kiểm tra/khôi phục trên giao diện.

Đây là kiểm thử logic ứng dụng, lưu trữ và giao diện với dữ liệu riêng. Chưa phải xác nhận Android chuyển đủ 1.000 thông báo thật từ ngân hàng, cũng không phải cam kết thời gian xử lý trên mọi thiết bị. Bài chạy có gián đoạn khi tiến trình kiểm thử ở nền; không dùng thời gian tổng của lần chạy này làm số đo hiệu năng sản phẩm.

## Kết quả build ngày 17/11/2026

Đã build thành công APK `debug`, APK `qa` và APK instrumentation `qaAndroidTest`. Manifest của runner trỏ đến `com.example.smartpay.qa`, không phải package sử dụng hằng ngày. Cả 46 unit test đạt, gồm 13 bài mới cho định dạng sao lưu: round-trip tiếng Việt, checksum, phiên bản, dữ liệu thiếu/sai, khóa trùng, ngày tháng, tệp cắt cụt/quá lớn, giới hạn bản ghi và JSON lồng quá sâu. Android Lint không có error (debug còn 21 warning, qa còn 22 warning).

Theo lựa chọn chỉ build APK của người dùng, lần này không cài app hoặc chạy kiểm thử trên điện thoại. Bốn bài instrumentation mới về sao lưu SQLite và một bài về xác nhận trên giao diện đã biên dịch nhưng **chưa chạy**. Luồng chọn tệp Android, khôi phục thực tế và hành vi giữ APK sau instrumentation vẫn cần kiểm tra trên thiết bị; không coi kết quả unit test là thay thế cho những bước này.

## Kiểm tra phiên bản có chu trình sử dụng

Build APK `debug`, `qa`, `qaAndroidTest` thành công. **56 unit test đạt**, gồm 10 bài mới cho vòng lặp: đổi bước theo dữ liệu, ưu tiên kiểm tra thông báo, sử dụng hoàn toàn bằng nhập tay, ngưỡng ngân sách theo đúng tháng, tổng kết thu/chi, giữ hạn mức tháng đích, chuyển năm, ngày hợp lệ và lọc danh mục cần kiểm tra. Lint không có error (debug 22 warning, qa 23 warning).

Đã biên dịch thêm 3 bài instrumentation về lưu thu nhập/chống gửi trùng, giữ ngân sách nhiều tháng và rollback kế hoạch; thêm 2 bài giao diện về hành trình lập kế hoạch → ghi chi → tổng kết → lập tháng sau và giữ biểu mẫu khi lưu lỗi. Các bài này chưa chạy trên điện thoại, theo lựa chọn chỉ build APK. Không thay đổi schema SQLite hoặc xóa dữ liệu hiện có để bổ sung chu trình này.

## Kiểm thử trên điện thoại ngày 18/11/2026

Sau khi người dùng kết nối lại OPPO CPH2457 / Android 14, đã chạy `:app:connectedQaAndroidTest`: **26/26 bài đạt, 0 lỗi, 0 bỏ qua**. Bao gồm 9 bài nhật ký thông báo (có đợt 1.000 giao dịch giả lập), 2 bài repository, 6 bài giao diện, 3 bài lưu trữ cho chu trình thu chi, 4 bài sao lưu/khôi phục, 1 bài database và 1 bài xác nhận package kiểm thử.

Các bài từng chỉ biên dịch ở lần build trước nay đã chạy thành công: lập ngân sách → ghi chi → tổng kết → lập tháng sau; giữ biểu mẫu khi lưu lỗi; giữ hạn mức nhiều tháng; chống gửi trùng; sao lưu/khôi phục SQLite và rollback khi nhập lỗi. Việc thử lại sau lần ghi lỗi không làm tăng số giao dịch ngoài dự kiến trong các tình huống đã kiểm tra.

Kiểm thử dùng `com.example.smartpay.qa` và DB/prefs riêng. Sau khi kết thúc, package SmartPay chính vẫn hiện diện với cùng UID như trước khi chạy; QA và APK runner được giữ lại đúng cấu hình. Đã mở lại MainActivity của SmartPay Test thành công. Báo cáo: `app/build/reports/androidTests/connected/qa/index.html`.

Đây là kiểm thử bằng dữ liệu giả lập, không phát giao dịch thật tại ngân hàng và không cấp thêm quyền đọc thông báo ngân hàng cho QA. Các bài sao lưu hiện kiểm tra codec/SQLite và bước xác nhận trong app; chưa phải kiểm thử hoàn chỉnh thao tác chọn tệp với nhà cung cấp tài liệu Android.

## Tổng tạm tính — 18/11/2026

Nhật ký `PENDING`/`REVIEW` có số tiền và chiều thu/chi được tính ngay, kể cả chưa có danh mục. Dữ liệu tạm tính được suy ra từ nhật ký hiện có, không đổi schema hoặc chèn giao dịch giả vào lịch sử. Khi chuyển sang giao dịch đã ghi, số tiền chỉ xuất hiện một lần trong tổng. Khoản chưa phân loại chỉ cộng tổng chi, không tự gán vào ngân sách một danh mục bất kỳ.

Đã đạt **63 unit test và 29 instrumentation test** trên OPPO CPH2457 / Android 14; không lỗi hoặc bỏ qua. Bao gồm tổng tiền ổn định qua 10 lô của đợt 1.000 khoản, mở lại DB, rollback, chống trùng theo khóa/mã, sửa tiền/chiều khi xác nhận, bỏ qua, giới hạn tháng và giao diện Trang chủ/ngân sách/tổng kết. Build debug/QA/runner thành công; lint debug có 0 error, 22 warning. Đã cập nhật SmartPay chính bằng `adb install -r`, giữ package/UID hiện có, và mở ứng dụng thành công.

## Phân loại trực tiếp trong Giao dịch — 18/11/2026

Thẻ đếm giao dịch cần kiểm tra có thể bấm để chuyển sang bộ lọc Cần kiểm tra. Mỗi khoản trong danh sách có bộ chọn danh mục và nút xác nhận; giữ nguyên phạm vi tháng/danh mục đang xem. Chỉ bỏ khoản khỏi danh sách sau khi dữ liệu đã lưu được cập nhật, không ẩn trước khi ghi thành công. Hết khoản cần kiểm tra có thể quay lại toàn bộ giao dịch hoặc xem tổng kết.

Build debug và lint đã đạt (0 error, 22 warning). Lần chạy toàn bộ có 30/31 bài đạt; một bài mới chọn nhầm giữa vùng cuộn ngang và dọc. Sau khi sửa bộ chọn trong test, đã chạy lại **10/10 bài giao diện đạt**, gồm hai bài mới: bấm thẻ → lọc → phân loại từng khoản → danh sách hết → xem tất cả → mở lại DB vẫn giữ danh mục; và đợi dữ liệu đã ghi trước khi bỏ khoản khỏi danh sách. Bài kiểm tra xác nhận số lượng giao dịch, ngày, tổng thu/chi không đổi sau phân loại. Dữ liệu test dùng DB riêng trong package QA; đã cập nhật SmartPay chính bằng `install -r`.
