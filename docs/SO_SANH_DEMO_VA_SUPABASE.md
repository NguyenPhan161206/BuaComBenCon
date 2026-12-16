# Đối chiếu chế độ Demo cục bộ và Supabase Backend

Bảng so sánh hành vi giữa nguồn dữ liệu mẫu cục bộ (`DemoStore`) và kết nối Supabase (`SupabaseRepository`).

| Tiêu chí | Chế độ Demo (`DemoStore` / `DemoRepositories`) | Chế độ Supabase (`SupabaseRepository`) |
| :--- | :--- | :--- |
| **Lưu trữ dữ liệu** | `SharedPreferences` trên thiết bị. | PostgreSQL 17 trên Supabase (local hoặc Cloud). |
| **Vai trò & Đăng nhập** | Đổi vai trò tự do qua nút chọn vai trò ở thanh trên cùng. | Đăng nhập bằng email/mật khẩu qua Supabase Auth; vai trò lấy từ `profiles.role`. |
| **Phạm vi dữ liệu** | Toàn bộ dữ liệu mẫu hiển thị chung trên một thiết bị. | Lọc chặt theo chính sách RLS cho từng tài khoản và đợt được phân công. |
| **Mốc thời gian & Hạn** | Kiểm tra đơn giản trên dữ liệu mẫu cục bộ. | Kiểm tra bằng đồng hồ server `clock_timestamp()` theo 7 mốc thời gian của đợt. |
| **Thao tác ghi & Đồng thời** | Ghi trực tiếp vào `DemoStore` và gọi `save()`. | Đi qua RPC `SECURITY DEFINER` có khóa dòng `FOR UPDATE` (`lock_campaign`). |
| **Chỉ số báo cáo** | Lưu trực tiếp các trường `pledged`, `confirmed`, `prepared` và đếm `RECEIVED`. | `pledged_supply`, `confirmed_supply`, `prepared_supply` tách riêng; `received` đếm từ `handovers` qua `campaign_summary()`. |
| **Khôi phục dữ liệu** | Nút *Khôi phục dữ liệu mẫu* trong màn Tài khoản. | Dữ liệu thật trên server không có nút reset từ app; local reset bằng `supabase db reset`. |
