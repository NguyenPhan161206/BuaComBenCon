# Bảo mật RLS, Xử lý đồng thời & Kiểm thử SQL

Tài liệu ghi nhận các quyết định thiết kế bảo mật, cơ chế chống tranh chấp đồng thời và phạm vi kiểm thử tự động trong `supabase/tests/01_business_rules_test.sql`.

---

## 1. Mô hình bảo mật dữ liệu (RLS + RPC)

- **Nguyên tắc chỉ đọc qua PostgREST:** Toàn bộ **9 bảng** (`profiles`, `campaigns`, `campaign_volunteers`, `recipients`, `registrations`, `tickets`, `handovers`, `commitments`, `audit_logs`) đều bật RLS và thu hồi quyền mặc định từ `PUBLIC`, `anon`, `authenticated`. Người dùng đã đăng nhập chỉ được `GRANT SELECT` trên 5 bảng (`profiles`, `campaigns`, `registrations`, `tickets`, `commitments`).
- **Tập trung toàn bộ thao tác ghi vào RPC:** Mọi thay đổi trạng thái hoặc số liệu đều thực thi qua 13 hàm PL/pgSQL `SECURITY DEFINER` (`SET search_path = ''`), kiểm tra vai trò, quyền sở hữu đợt và đồng hồ server (`clock_timestamp()`).
- **Phạm vi truy cập theo vai trò:**
  - `caregiver`: chỉ đọc hồ sơ và vé của chính mình (`user_id = auth.uid()`).
  - `coordinator`: quản lý đợt do mình tạo (`coordinator_id = auth.uid()`).
  - `volunteer`: chỉ xem các đợt được phân công trong `campaign_volunteers`; không đọc trực tiếp bảng `registrations`.
  - `donor`: chỉ xem cam kết của mình (`donor_id = auth.uid()`) và số liệu tổng hợp của đợt đã công bố qua `campaign_summary()`.
- **An toàn kết nối từ Android:** `SupabaseRepository` chỉ chấp nhận HTTPS hoặc địa chỉ local (`10.0.2.2`, `127.0.0.1`, `localhost`), tắt redirect tự động, chỉ dùng publishable key kèm JWT của người dùng và tự động gia hạn token qua `refresh_token` khi còn dưới 30 giây.

---

## 2. Cơ chế toàn vẹn và xử lý đồng thời

| Rủi ro nghiệp vụ | Giải pháp triển khai trên PostgreSQL |
| :--- | :--- |
| Hai thiết bị tranh suất cuối cùng hoặc hủy khi đang giao | Mọi RPC thay đổi suất đều gọi `lock_campaign()` dùng `SELECT ... FROM public.campaigns WHERE id = p_campaign_id FOR UPDATE` ngay đầu giao dịch để thống nhất thứ tự khóa. |
| Phát trùng suất hoặc gửi lại yêu cầu `confirm_handover` sau timeout | Ràng buộc `UNIQUE (registration_id)` trên `handovers`; `confirm_handover()` kiểm tra bản ghi `handovers` trước và trả `already_recorded: true` nếu đã giao. |
| Kiểm tra mã vé làm tăng nhầm số đã trao | Tách riêng `verify_ticket()` (chỉ đọc và kiểm tra điều kiện) khỏi `confirm_handover()` (ghi `handovers`, đánh dấu `tickets.is_used = true`, cập nhật `RECEIVED`). |
| Đăng ký trùng người nhận qua kênh tự đăng ký và đăng ký hộ | Tách bảng `recipients` với `UNIQUE (name_key, phone)` và ràng buộc `UNIQUE (campaign_id, recipient_id)` trên `registrations`. |
| Hồ sơ thiếu thông tin nộp sớm chiếm chỗ hồ sơ đủ thông tin | Xếp thứ tự theo `ORDER BY completed_info_at ASC, queue_number ASC`; lưu tách `reviewed_at` để hồ sơ xét muộn vẫn vào đúng thứ tự hàng chờ. |

---

## 3. Các ca kiểm thử tự động trong `01_business_rules_test.sql`

Bộ kiểm thử chạy trong một giao dịch `BEGIN ... ROLLBACK` với `SET LOCAL plpgsql.check_asserts = on` nhằm đảm bảo không làm bẩn dữ liệu mẫu:

1. **Bổ sung muộn & điều kiện xét (`qa-allocate`):** Hồ sơ đủ thông tin sớm hơn (`early-completion`) được cấp `ALLOCATED`, hồ sơ đủ thông tin muộn hơn (`late-completion`) vào `WAITING`, hồ sơ bị từ chối chuyển `REJECTED`, hồ sơ chưa xét giữ `PENDING`.
2. **Trùng mốc thời gian (`qa-tie`):** Khi hai hồ sơ có cùng `completed_info_at`, hồ sơ có `queue_number` nhỏ hơn (`tie12`) được ưu tiên cấp suất trước `tie13`.
3. **Xét muộn, hủy suất & cấp lại:** Hồ sơ `late-review` được xét đạt sau khi đã phân bổ lần đầu sẽ vào `WAITING` trước các hồ sơ có `completed_info_at` muộn hơn; khi `early-completion` hủy, vé bị thu hồi (`is_revoked = true`) và `reallocate_meal()` cấp đúng suất trống cho `late-review`.
4. **Giới hạn sức chứa (`35/30/5` trên `qa-capacity`):** 35 hồ sơ hợp lệ cho đợt 30 suất tạo đúng `30 ALLOCATED` và `5 WAITING`.
5. **Quyền đọc của tình nguyện viên & giao nhận idempotent (`qa-pickup`):** Tình nguyện viên chỉ thấy đợt được phân công, không đọc được bảng `registrations`; `verify_ticket()` giữ nguyên số đã trao bằng `0`; gọi `confirm_handover()` hai lần liên tiếp chỉ ghi nhận đúng `1` lượt giao và lần thứ hai trả `already_recorded = true`.
