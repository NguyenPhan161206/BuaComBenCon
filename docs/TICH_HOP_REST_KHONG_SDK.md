# Tích hợp Supabase REST trực tiếp trên Android (không dùng SDK)

Ghi chú kỹ thuật về lựa chọn cài đặt tầng kết nối mạng trong `app/src/main/kotlin/vn/edu/buacombencon/data/remote/SupabaseRepositories.kt`.

## 1. Bối cảnh lựa chọn
- Project sử dụng AGP `9.4.1` với Kotlin tích hợp sẵn, Gradle `9.6.0` và `compileSdk = 36`.
- Thay vì thêm các thư viện nặng (Supabase Kotlin SDK, Ktor Client, Kotlinx Serialization) dễ phát sinh xung đột phiên bản với bộ build cục bộ, tầng `data/remote/` sử dụng trực tiếp API chuẩn có sẵn trên Android/JDK: `java.net.HttpURLConnection` và `org.json` (`JSONObject`, `JSONArray`).

## 2. Thiết kế lớp `SupabaseRepository`
- **Kiểm tra địa chỉ kết nối trong `init`:** chỉ cho phép `https`, hoặc `http` với host cục bộ (`10.0.2.2`, `127.0.0.1`, `localhost`); không chứa `userInfo`, `query`, `ref` và tắt `instanceFollowRedirects = false`.
- **Timeout & Header chuẩn:** `connectTimeout = 6_000 ms`, `readTimeout = 10_000 ms`; tự động gắn `apikey` (publishable key) và `Authorization: Bearer <access_token>`.
- **Phân trang an toàn (`rows()`):** đọc dữ liệu theo từng trang `limit=500&offset=...` cho đến khi trang trả về ít hơn 500 bản ghi.
- **Đồng bộ luồng (`@Synchronized` & `SingleThreadExecutor`):** `signIn()` và `rpc()` được đồng bộ hóa; `MealActions` chạy tác vụ trên `Executors.newSingleThreadExecutor()` và trả kết quả về UI qua `runOnUiThread`.
- **Chuẩn hóa lỗi (`ApiError`):** phân tích JSON lỗi (`message` hoặc `msg`) từ `errorStream` của Supabase để hiển thị thông báo tiếng Việt rõ ràng cho người dùng.
