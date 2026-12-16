# Cơ chế chống giao trùng và xử lý lỗi mạng khi phát suất

Tài liệu mô tả cách bảo đảm mỗi vé chỉ giao đúng một lần ngay cả khi có nhiều thiết bị thao tác đồng thời hoặc mất kết nối giữa chừng.

## 1. Tách kiểm tra mã khỏi xác nhận giao
- `verify_ticket(p_ticket_code, p_campaign_id)` chỉ đọc và kiểm tra:
  - Tình nguyện viên có quyền phát ở đợt đang chọn (`can_distribute`).
  - Mã tồn tại và thuộc đúng `p_campaign_id`.
  - Vé chưa dùng (`NOT is_used`), chưa bị thu hồi (`NOT is_revoked`) và hồ sơ đang ở trạng thái `ALLOCATED`.
  - Thời điểm hiện tại nằm trong `greatest(valid_from, pickup_starts_at)` và `least(valid_until, pickup_ends_at)`.
  - Tổng số bản ghi `handovers` của đợt nhỏ hơn `prepared_supply`.
- Bước kiểm tra này **không** tạo bản ghi `handovers` và không làm tăng số suất đã trao.

## 2. Xác nhận giao 1 lần và Idempotency (`confirm_handover`)
1. Kiểm tra `can_distribute(p_campaign_id)`.
2. Khóa dòng đợt bằng `SELECT 1 FROM public.campaigns WHERE id = p_campaign_id FOR UPDATE`.
3. Kiểm tra bảng `handovers` theo `registration_id`:
   - Nếu đã tồn tại bản ghi: trả về `{"already_recorded": true, "handover_time": ...}` mà **không** báo lỗi hay ghi trùng.
   - Nếu chưa tồn tại: gọi lại `verify_ticket()`, sau đó chèn `handovers` (có `UNIQUE(registration_id)`), cập nhật `tickets.is_used = true`, `registrations.status = 'RECEIVED'` và ghi `audit_logs` trong cùng 1 giao dịch.

## 3. Xử lý khi Android gặp `IOException`
- Khi mạng rớt ngay lúc gọi `confirm_handover()`, `MealActions.showError()` hiển thị thông báo *"Không nhận được phản hồi từ Supabase. Làm mới dữ liệu trước khi gửi lại."*
- Nhờ cơ chế idempotent trên server, nếu người dùng làm mới hoặc gửi lại yêu cầu sau khi có mạng, lượt giao đã thành công trước đó sẽ không bị tính hai lần.
