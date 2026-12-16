# Mô hình dữ liệu ERD (Supabase PostgreSQL)

Sơ đồ quan hệ thực thể cho 9 bảng lõi được khởi tạo trong `supabase/migrations/20261124000001_initial_schema.sql`.

```mermaid
erDiagram
    profiles ||--o{ campaigns : "tạo (coordinator_id)"
    profiles ||--o{ campaign_volunteers : "phân công (volunteer_id)"
    campaigns ||--o{ campaign_volunteers : "gồm (campaign_id)"
    campaigns ||--o{ registrations : "nhận hồ sơ"
    recipients ||--o{ registrations : "định danh"
    profiles ||--o{ registrations : "nộp / xét / hỗ trợ"
    registrations ||--o| tickets : "cấp vé (1-1)"
    registrations ||--o| handovers : "giao suất (1-1)"
    campaigns ||--o{ handovers : "thuộc đợt"
    profiles ||--o{ handovers : "xác nhận (volunteer_id)"
    campaigns ||--o{ commitments : "đồng hành"
    profiles ||--o{ commitments : "nhà hảo tâm"
    profiles ||--o{ audit_logs : "tác nhân (actor_id)"
```

## Tóm tắt ràng buộc toàn vẹn chính

| Bảng | Khóa chính & Duy nhất | Ràng buộc `CHECK` / Ghi chú |
| :--- | :--- | :--- |
| `profiles` | `id` (FK `auth.users`) | `role IN ('caregiver', 'coordinator', 'volunteer', 'donor')`. |
| `campaigns` | `id` (`TEXT`) | `prepared_supply <= confirmed_supply`; chuỗi 7 mốc thời gian theo thứ tự `campaign_schedule_order`. |
| `campaign_volunteers` | `(campaign_id, volunteer_id)` | Xác định tình nguyện viên được phép phát suất ở từng đợt. |
| `recipients` | `id`, `UNIQUE (name_key, phone)` | Tách danh tính người nhận khỏi tài khoản đăng nhập. |
| `registrations` | `id`, `queue_number` (`IDENTITY`), `UNIQUE (campaign_id, recipient_id)` | `status IN ('PENDING', 'REJECTED', 'ALLOCATED', 'WAITING', 'RECEIVED', 'CANCELLED')`. |
| `tickets` | `id`, `UNIQUE (registration_id)`, `UNIQUE (ticket_code)` | Mỗi hồ sơ tối đa 1 vé hoạt động tại một thời điểm. |
| `handovers` | `id`, `UNIQUE (registration_id)` | Bảo đảm mỗi hồ sơ chỉ được ghi nhận giao suất đúng 1 lần; `verification_method IN ('QR_SCAN', 'SHORT_CODE', 'MANUAL_DISPATCH')`. |
| `commitments` | `id` | `quantity > 0`; `cadence IN ('Theo đợt', 'Mong muốn theo tuần', 'Mong muốn theo tháng')`. |
| `audit_logs` | `id` (`BIGSERIAL`) | Lưu dấu vết `SUBMIT`, `REVIEW`, `ALLOCATE`, `CANCEL`, `REALLOCATE`, `HANDOVER`. |
