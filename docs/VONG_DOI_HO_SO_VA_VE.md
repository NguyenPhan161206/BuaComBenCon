# Vòng đời hồ sơ đăng ký và vé nhận suất

Tài liệu mô tả các trạng thái hợp lệ của bảng `registrations` và bảng `tickets` trong quy trình xử lý trên Supabase.

```mermaid
stateDiagram-v2
    [*] --> PENDING : submit_registration()
    PENDING --> PENDING : complete_registration() / review_registration(true) trước phân bổ
    PENDING --> REJECTED : review_registration(false)
    PENDING --> ALLOCATED : allocate_campaign_meals() trong confirmed_supply
    PENDING --> WAITING : allocate_campaign_meals() vượt chỉ tiêu hoặc review muộn
    WAITING --> ALLOCATED : reallocate_meal() khi có suất trống
    ALLOCATED --> RECEIVED : confirm_handover()
    PENDING --> CANCELLED : cancel_registration() trước hạn hủy
    WAITING --> CANCELLED : cancel_registration() trước hạn hủy
    ALLOCATED --> CANCELLED : cancel_registration() + thu hồi vé
    CANCELLED --> PENDING : submit_registration() đăng ký lại cùng đợt
```

## Trạng thái vé (`tickets`) đi kèm

| Trạng thái hồ sơ | Trạng thái vé trong `tickets` | Ý nghĩa nghiệp vụ |
| :--- | :--- | :--- |
| `PENDING` / `WAITING` / `REJECTED` | Chưa có bản ghi vé | Chưa được cấp suất nên chưa có mã QR hoặc mã ngắn. |
| `ALLOCATED` | `is_used = false`, `is_revoked = false` | Vé đang có hiệu lực trong khung giờ `valid_from` – `valid_until`. |
| `CANCELLED` | `is_revoked = true` | Vé bị thu hồi ngay khi hủy; tình nguyện viên kiểm tra mã sẽ bị từ chối. |
| `RECEIVED` | `is_used = true` | Vé đã sử dụng để nhận suất; mọi lần quét/nhập lại sau đó đều báo đã dùng. |
