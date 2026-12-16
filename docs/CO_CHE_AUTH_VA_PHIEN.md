# Cơ chế xác thực Supabase Auth và quản lý phiên

Tài liệu tóm tắt cách `SupabaseRepository` xử lý đăng nhập, xác nhận email, khôi phục mật khẩu và làm mới token.

## 1. Luồng đăng nhập và gán vai trò
1. Gửi `POST /auth/v1/token?grant_type=password` với `email` và `password`.
2. Nhận `access_token`, `refresh_token`, `expires_in` và lưu `expiresAt` trong bộ nhớ.
3. Gọi `GET /rest/v1/profiles?select=role,full_name,phone&id=eq.<userId>` để lấy vai trò (`caregiver`, `coordinator`, `volunteer`, `donor`).
4. Khi đăng ký tài khoản mới (`POST /auth/v1/signup`), trigger `create_caregiver_profile` trên `auth.users` tự động tạo bản ghi `profiles` với vai trò mặc định `caregiver`.

## 2. Xác nhận email & khôi phục mật khẩu
- **Đăng ký & xác nhận:** `signUp()` gọi `/auth/v1/signup`, sau đó `confirmSignup()` gọi `/auth/v1/verify` với `type = "signup"` và mã OTP.
- **Khôi phục mật khẩu:** `requestPasswordReset()` gọi `/auth/v1/recover`; ở môi trường local, Mailpit (`127.0.0.1:54324`) nhận email mẫu từ `supabase/templates/recovery.html`. `resetPassword()` xác thực OTP với `type = "recovery"` rồi cập nhật mật khẩu bằng phiên vừa nhận.

## 3. Tự động làm mới phiên (`bearer()`)
- Trước mỗi request cần xác thực (`authenticated = true`), `bearer()` kiểm tra `expiresAt - System.currentTimeMillis() < 30_000`.
- Nếu sắp hết hạn, hàm tự gọi `POST /auth/v1/token?grant_type=refresh_token` để cập nhật `access_token` và `refresh_token` mới trước khi gửi request nghiệp vụ.
- Trên nhánh `main` sau này, cơ chế lưu phiên được mở rộng thêm bằng `SessionStorage.kt` để khôi phục phiên mã hóa sau khi khởi động lại ứng dụng.
