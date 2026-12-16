# Mốc thời gian đợt hỗ trợ và kiểm tra đồng hồ server

Mỗi đợt hỗ trợ trong bảng `campaigns` tuân theo ràng buộc thứ tự 7 mốc thời gian (`campaign_schedule_order`) và được kiểm tra bằng `clock_timestamp()` của PostgreSQL.

## 1. Thứ tự 7 mốc thời gian bắt buộc

```text
registration_closes_at <= completion_closes_at <= allocation_at
    <= cancellation_closes_at <= reallocation_closes_at
    <= pickup_starts_at < pickup_ends_at
```

| Mốc thời gian | Tác động nghiệp vụ |
| :--- | :--- |
| `registration_closes_at` | Khóa nhận hồ sơ mới (`submit_registration`) và khóa mở lại tiếp nhận (`set_registration_open`). |
| `completion_closes_at` | Hạn chót bổ sung thông tin (`complete_registration`); hồ sơ có `completed_info_at` sau mốc này không được xét đạt. |
| `allocation_at` | Thời điểm sớm nhất điều phối viên được chạy phân bổ lần đầu (`allocate_campaign_meals`). |
| `cancellation_closes_at` | Hạn chót người chăm sóc hoặc điều phối viên được hủy suất (`cancel_registration`). |
| `reallocation_closes_at` | Hạn chót xét hồ sơ, phân bổ lần đầu và cấp lại suất trống từ hàng chờ (`reallocate_meal`). |
| `pickup_starts_at` – `pickup_ends_at` | Khung giờ hiệu lực của vé (`tickets.valid_from` – `valid_until`) khi kiểm tra và giao suất. |

## 2. Quy tắc mặc định khi tạo đợt (`create_campaign`)
- Yêu cầu `pickup_starts_at - interval '2 hours' > clock_timestamp()` và `pickup_ends_at > pickup_starts_at`.
- Các mốc mặc định được tính lùi theo `pickup_starts_at` (múi giờ `Asia/Ho_Chi_Minh`):
  - Đóng nhận hồ sơ: `-2 giờ`
  - Đóng bổ sung: `-90 phút`
  - Giờ phân bổ: `-75 phút`
  - Đóng hủy suất: `-45 phút`
  - Đóng cấp lại: `-30 phút`
