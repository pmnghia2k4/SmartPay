# SmartPay Admin

Website quản trị dùng chung Supabase với ứng dụng Android. Trang tổng quan hiển thị số tài khoản và lượt đăng ký trong 7 hoặc 30 ngày theo giờ Việt Nam. Quản trị viên có thể tra cứu người dùng, khóa hoặc mở khóa có lý do, xem nhật ký, kiểm tra dịch vụ và thay đổi tên hiển thị của mình.

## Chạy trên máy

Mở terminal tại thư mục `admin-web`. Nếu vừa tải mã nguồn về, chạy `npm.cmd ci` để cài các gói theo tệp khóa.

Tệp `.env.local` cần có hai biến trỏ đến cùng dự án với ứng dụng Android.

```dotenv
VITE_SUPABASE_URL=https://<project-ref>.supabase.co
VITE_SUPABASE_PUBLISHABLE_KEY=sb_publishable_...
```

Vite đưa các biến trên vào mã chạy trên trình duyệt. Chỉ dùng khóa publishable ở đây. Giữ khóa quản trị máy chủ và mật khẩu cơ sở dữ liệu bên ngoài website.

Chạy `npm.cmd run dev` rồi mở địa chỉ mà Vite in ra, thường là [localhost:5173](http://localhost:5173/). Đăng nhập bằng email và mật khẩu SmartPay của quản trị viên. Đăng xuất khi dùng xong trên máy dùng chung.

## Phân quyền và dữ liệu

Dự án đã chạy thành công `setup-admin.local.sql` có thể sử dụng ngay. Khi dựng cơ sở dữ liệu riêng, chạy các tệp trong [supabase/migrations](../supabase/migrations) theo thứ tự tên, rồi cấp quyền cho tài khoản đã xác nhận email bằng cách thêm đúng UUID vào `smartpay_private.administrators` từ SQL Editor với quyền chủ dự án.

Máy chủ kiểm tra quyền quản trị cho từng thao tác. Website hiển thị thông tin tài khoản và trạng thái hệ thống. Quản trị viên không được cấp quyền đọc ví của người khác.

Để gửi trạng thái tới Android, chạy [SQL bật Realtime](../supabase/migrations/202612150002_realtime_account_status.sql) một lần trên Supabase. Khi khóa, `profiles.is_active` chuyển thành `false`. Chính sách dữ liệu chặn truy cập ví trên máy chủ. Android tự đăng xuất khi nhận thay đổi qua Realtime hoặc khi kiểm tra lại trạng thái. Nếu máy ngoại tuyến hoặc tiến trình bị tạm dừng, thiết bị cần kết nối lại hoặc mở lại ứng dụng để nhận trạng thái. Dữ liệu ví vẫn được giữ nguyên. Nhật ký ghi lại người thao tác, thời điểm và lý do.

## Kiểm thử

- `npm.cmd test` chạy kiểm thử PostgreSQL cục bộ trong bộ nhớ và kiểm thử giao diện với Supabase giả lập. Bộ kiểm thử không thay đổi người dùng thật.
- `npm.cmd run lint` kiểm tra mã nguồn.
- `npm.cmd run build` kiểm tra TypeScript và tạo bản tĩnh trong `dist`.
