# CT-03 Thông báo kết quả trong app

## Kết quả bàn giao

Người chăm sóc đọc được hộp thông báo của chính mình. Mỗi thông báo dẫn về đúng hồ sơ, kể cả hồ sơ ở Lịch sử. Bản MVP hiển thị kết quả trên màn **Đăng ký** và chưa có hộp thông báo. Hồ sơ đăng ký hộ chưa gắn tài khoản tiếp tục được thông tin qua điều phối viên hoặc bàn hỗ trợ. [Kế hoạch MVP 04](../MVP/04_KE_HOACH_XEM_MA_NHAN.md)

## Các bước thực hiện

1. **Lưu sự kiện phía Supabase.** Thêm bảng thông báo chứa ID, `user_id`, `campaign_id`, `registration_id`, loại sự kiện, dữ liệu hiển thị tối thiểu, thời điểm lưu và `read_at`. Tạo chỉ mục theo tài khoản và thứ tự thời gian. RLS cho chủ thông báo đọc. RPC `mark_notification_read` chỉ ghi `read_at` của chính người gọi và trả cùng kết quả khi đánh dấu lại. Mọi đường tạo thông báo là nội bộ server.
2. **Tạo thông báo cùng giao dịch với thay đổi nghiệp vụ.** Dùng trigger ở `registrations` so sánh giá trị cũ/mới để nhận diện xét đạt, từ chối, cấp suất lần đầu, vào hàng chờ, cấp lại và hủy. Nếu một lần xét muộn vừa duyệt vừa chuyển `WAITING`, ghi một thông báo vào hàng chờ. Phân biệt cấp lại bằng chuyển trạng thái `WAITING → ALLOCATED`. Chỉ tạo khi `user_id` có giá trị và có chuyển đổi nghiệp vụ thực. Giao dịch rollback, cập nhật không đổi và retry đã xử lý giữ nguyên số thông báo.
3. **Bắt thay đổi lịch hoặc điểm phát.** Cùng CT-01, theo dõi thay đổi thực của khung phát, mốc hạn hoặc địa điểm trên dòng `campaigns`. Tạo một thông báo cho mỗi hồ sơ còn hoạt động và có chủ tài khoản tại đợt (`PENDING`, `WAITING`, `ALLOCATED`). Ghi các giá trị cần hiển thị ở thời điểm thay đổi. Việc sửa nguồn suất hoặc ghi chú nội bộ không phát thông báo lịch.
4. **Nối hộp thông báo Android.** Thêm mục **Thông báo** cho Người chăm sóc. Tải danh sách theo `created_at DESC, id DESC`, phân trang, hiển thị số chưa đọc và đánh dấu đã đọc khi mở mục. Khi mở từ thông báo, tải kết quả hiện tại của hồ sơ bằng phiên đang đăng nhập. Lỗi mạng cho thử lại. Xóa dữ liệu hộp thông báo và kết quả tải của phiên cũ khi đăng xuất hoặc đổi tài khoản.
5. **Giữ nội dung vừa đủ.** Hiển thị tên đợt, sự kiện và lịch hoặc điểm phát nếu thay đổi. Vé và dữ liệu cá nhân được đọc ở màn hồ sơ theo quyền hiện có. Chỉ tích hợp thông báo trong app. Chạy bộ ca sau khi ghép CT-01 để kiểm tra đường thay đổi lịch.

## Kiểm thử và nghiệm thu

| Ca | Tài khoản | Dữ liệu phải thấy |
| --- | --- | --- |
| Xét, phân bổ, chờ, cấp lại | ĐP1 → G1 và G2 | Mỗi chủ hồ sơ nhận đúng sự kiện, bấm vào mở đúng hồ sơ với trạng thái mới nhất. |
| Hủy và xem lịch sử | G1 → G1 | Có thông báo hủy, mở đúng hồ sơ đã hủy, mã cũ mất hiệu lực. |
| Dời lịch hoặc đổi điểm phát | ĐP1 → G1, G2 | Hồ sơ đang hoạt động nhận một thông báo với lịch/điểm phát mới. Hồ sơ đã hủy hoặc thuộc đợt khác không nhận. |
| Xử lý lặp và lỗi server | ĐP1 → chủ hồ sơ | Gửi lại thao tác hoặc rollback không sinh thông báo thừa. |
| Đọc lại và đổi tài khoản | G1 → G2 | Trạng thái đã đọc của G1 giữ khi mở lại app. G2 không đọc hoặc đánh dấu mục của G1. |

Ca hoàn thành khi sự kiện, số chưa đọc và hồ sơ đích khớp qua ít nhất hai tài khoản, với kết quả quyền đọc/ghi được xác nhận trên Supabase local.
