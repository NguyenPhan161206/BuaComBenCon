# Sơ đồ luồng dữ liệu & Danh mục API / RPC

Tài liệu tóm tắt đường đi dữ liệu giữa Android Client (`SupabaseRepository`, `MealActions`) và Supabase Backend (`Auth`, `PostgREST`, `PL/pgSQL RPC`).

---

## 1. Luồng gọi từ UI xuống Supabase

```mermaid
sequenceDiagram
    participant UI as Role Controller
    participant MA as MealActions
    participant SR as SupabaseRepository
    participant SB as Supabase (Auth / PostgREST / RPC)

    UI->>MA: Yêu cầu nghiệp vụ (ví dụ: register / updateSupply)
    MA->>MA: Hiện dialog tải & đẩy sang SingleThreadExecutor
    MA->>SR: rpc(name, args)
    SR->>SR: bearer() kiểm tra hạn token (< 30s -> refresh_token)
    SR->>SB: POST /rest/v1/rpc/<name> (apikey + Bearer JWT)
    SB->>SB: Kiểm tra quyền RLS/helper + lock_campaign (FOR UPDATE) + xử lý
    SB-->>SR: JSON result / HTTP error
    MA->>SR: snapshot() tải lại dữ liệu mới theo vai trò
    SR-->>MA: ScreenData
    MA-->>UI: runOnUiThread() cập nhật giao diện hoặc báo lỗi
```

---

## 2. Các Endpoint HTTP được `SupabaseRepository` sử dụng

| Nhóm | Method & Path | Mục đích |
| :--- | :--- | :--- |
| **Auth** | `POST /auth/v1/token?grant_type=password` | Đăng nhập email/mật khẩu, nhận `access_token` và `refresh_token`. |
| **Auth** | `POST /auth/v1/token?grant_type=refresh_token` | Tự động làm mới phiên khi `access_token` sắp hết hạn (`< 30s`). |
| **Auth** | `POST /auth/v1/signup` | Đăng ký tài khoản mới (trigger tự tạo hồ sơ `caregiver`). |
| **Auth** | `POST /auth/v1/recover` | Gửi mã khôi phục mật khẩu qua email (Mailpit khi chạy local). |
| **Auth** | `POST /auth/v1/verify` | Xác nhận OTP đăng ký (`type=signup`) hoặc khôi phục (`type=recovery`). |
| **PostgREST** | `GET /rest/v1/profiles?...` | Đọc `role`, `full_name`, `phone` của người dùng hiện tại. |
| **PostgREST** | `GET /rest/v1/commitments?...` | Đọc cam kết gần nhất của nhà hảo tâm (`role = donor`). |
| **PostgREST** | `GET /rest/v1/<table_or_query>` | Tải danh sách phân trang (`limit=500&offset=...`) trong `snapshot()`. |
| **RPC** | `POST /rest/v1/rpc/<function_name>` | Gọi các hàm nghiệp vụ `SECURITY DEFINER` trong PostgreSQL. |

---

## 3. Danh mục 13 RPC nghiệp vụ (`20261124000003_business_logic_rpcs.sql`)

| Tên hàm RPC | Vai trò được gọi | Tác dụng chính |
| :--- | :--- | :--- |
| `submit_registration` | `caregiver` / `coordinator` (đăng ký hộ) | Chuẩn hóa tên & SĐT, đối chiếu `recipients`, tạo hồ sơ `PENDING` hoặc tái kích hoạt hồ sơ `CANCELLED`. |
| `complete_registration` | `caregiver` sở hữu / `coordinator` | Bổ sung thông tin trước `completion_closes_at`, ghi mốc `completed_info_at`. |
| `review_registration` | `coordinator` quản lý đợt | Xét đạt/không đạt; đặt `REJECTED` nếu loại, `WAITING` nếu đợt đã phân bổ, giữ `PENDING` nếu chưa phân bổ. |
| `allocate_campaign_meals` | `coordinator` quản lý đợt | Phân bổ lần đầu theo `ORDER BY completed_info_at, queue_number` trong giới hạn `confirmed_supply`, cấp vé `issue_ticket()` và chuyển phần dư sang `WAITING`. |
| `cancel_registration` | `caregiver` sở hữu / `coordinator` | Hủy hồ sơ trước `cancellation_closes_at`, chuyển `CANCELLED` và thu hồi vé (`is_revoked = true`). |
| `reallocate_meal` | `coordinator` quản lý đợt | Lấy hồ sơ đầu tiên trong `WAITING` để cấp suất trống trước `reallocation_closes_at` và phát hành vé mới. |
| `verify_ticket` | `coordinator` / `volunteer` được gán | Kiểm tra mã thuộc đúng đợt, chưa dùng/chưa thu hồi, trong khung giờ nhận và chưa vượt `prepared_supply`. |
| `confirm_handover` | `coordinator` / `volunteer` được gán | Ghi `handovers`, đánh dấu `tickets.is_used = true`, chuyển `RECEIVED`; hỗ trợ idempotent (`already_recorded`). |
| `create_campaign` | `coordinator` | Tạo đợt hỗ trợ mới với chuỗi mốc thời gian tự tính trước giờ nhận tối thiểu 2 giờ. |
| `update_campaign_supply` | `coordinator` quản lý đợt | Cập nhật `confirmed_supply`, `prepared_supply` (`prepared <= confirmed`) và `note`, không thấp hơn số đã cấp/đã giao. |
| `set_registration_open` | `coordinator` quản lý đợt | Đóng/mở tiếp nhận hồ sơ mới khi còn trước `registration_closes_at`. |
| `campaign_summary` | Theo phạm vi đợt / đợt đã công bố | Trả về `pledged`, `confirmed`, `prepared`, `received` và 50 mốc giao gần nhất (cho vai trò phát suất). |
| `save_commitment` | `donor` | Lưu cam kết hỗ trợ của nhà hảo tâm vào `commitments` và cộng dồn `pledged_supply`. |

### Các hàm nội bộ (không cấp quyền gọi trực tiếp cho client)
- `create_caregiver_profile()` (Trigger trên `auth.users`): tự tạo dòng trong `profiles` với vai trò mặc định `caregiver`.
- `lock_campaign(p_campaign_id)`: khóa dòng `campaigns` bằng `FOR UPDATE` trước mọi thao tác thay đổi nguồn/suất.
- `issue_ticket(p_registration_id, p_campaign)`: sinh mã vé 12 ký tự hoa từ UUID và gắn khung giờ nhận hợp lệ.
- `current_user_role()`, `can_manage_campaign(p_campaign_id)`, `can_distribute(p_campaign_id)`: 3 hàm kiểm tra quyền dùng trong RLS và RPC.
