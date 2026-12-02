# CT-01 Cấu hình lịch, điểm phát và đầu mối của đợt

## Kết quả bàn giao

Điều phối viên phụ trách nhập điểm phát, đầu mối tổ chức, khung phát và năm mốc nghiệp vụ khi tạo đợt. Người chăm sóc và tình nguyện viên được phân công đọc cùng lịch. Bản MVP đã lưu các mốc trong bảng `campaigns`, tạo mốc từ giờ phát qua `create_campaign` và đang hiển thị thông tin hỗ trợ mẫu. [Kế hoạch MVP 01](../MVP/01_KE_HOACH_DOT_HO_TRO.md)

## Các bước thực hiện

1. **Giữ dữ liệu cũ.** Dùng lại `location`, `event_date`, `pickup_starts_at`, `pickup_ends_at` và năm cột hạn hiện có. Thêm trường tên đầu mối và thông tin liên hệ công khai của tổ chức, cho phép trống với đợt cũ. Màn chi tiết đợt cũ hiển thị giá trị đã lưu và ghi rõ khi chưa có đầu mối.
2. **Mở hợp đồng ghi lịch rõ ràng.** Thêm RPC `create_campaign_with_schedule` và `update_campaign_schedule` với tên tách khỏi các overload `create_campaign` đang dùng. Truyền khung phát và năm mốc dưới dạng timestamp có múi giờ, điểm phát và đầu mối. Gọi bằng phiên điều phối viên, lấy người sở hữu từ `auth.uid()`. Luồng tạo mới giữ hành vi phân công TNV hiện tại. Chỉ người sở hữu đợt được sửa.
3. **Kiểm tra trên server.** Dùng giờ Việt Nam `Asia/Ho_Chi_Minh` để chọn ngày và hiển thị. Áp dụng thứ tự `hạn nhận ≤ hạn bổ sung ≤ phân bổ ≤ hạn hủy ≤ chốt cấp lại ≤ bắt đầu phát < kết thúc phát`. Khi tạo, hạn nhận phải trong tương lai. Khi sửa, khóa dòng đợt, đối chiếu `updated_at` từ lúc mở form và chỉ cho chỉnh lịch, điểm phát và đầu mối nếu cả hạn nhận cũ lẫn hạn mới còn ở tương lai và đợt chưa phân bổ. Dùng lịch mới để cập nhật cả các trường trình bày cũ như `deadline` và `pickup_time`; các RPC đăng ký, phân bổ và phát tiếp tục kiểm tra timestamp nghiệp vụ.
4. **Nối Android.** Mở rộng form tạo đợt trong `CoordinatorController` và thêm mục **Sửa lịch và điểm phát** trong **Quản lý đợt**. Cho chọn ngày và giờ từng mốc, báo lỗi cạnh trường sai và giữ nội dung đang nhập khi bị từ chối. Nạp lại dữ liệu sau lưu. `SupabaseRepositories.snapshot` ánh xạ timestamp và đầu mối sang model màn hình. G1 thấy lịch, địa chỉ và đầu mối ở **Chi tiết**, TN1 thấy khung phát và địa chỉ tại **Phát suất**.
5. **Phối hợp CT-03.** Chốt rằng một lần thành công có thay đổi lịch hoặc điểm phát được lưu bằng đúng một lần cập nhật dòng `campaigns` trong giao dịch. CT-03 đọc thay đổi tại đây để tạo thông báo cho hồ sơ thuộc đợt. Gửi lại nội dung giống hệt giữ nguyên dữ liệu và không tạo sự kiện.

## Kiểm thử và nghiệm thu

| Ca | Tài khoản | Dữ liệu phải thấy |
| --- | --- | --- |
| Tạo với lịch khác mặc định | ĐP1 → G1, TN1 | Cùng mã đợt, khung phát, điểm phát và các mốc khớp giá trị lưu. G1 thấy đầu mối tổ chức đúng. |
| Sai thứ tự, thiếu dữ liệu, giờ đã qua | ĐP1 → ĐP1 | Server từ chối và chưa có bản ghi mới. Giờ trên điện thoại không thay đổi kết quả. |
| Sửa trước khi nhận hết hạn và tranh cập nhật | Hai phiên ĐP1 → G1, TN1 | Phiên mới có dữ liệu vừa lưu. Phiên cũ được yêu cầu tải lại. |
| Sửa đợt đã qua hạn, đã phân bổ hoặc ngoài phạm vi | ĐP1 hoặc ĐP2 → G1, TN1 | Lịch cũ và các vé đã cấp giữ nguyên. |
| Đợt MVP đã có dữ liệu | ĐP1, G1, TN1 | Vẫn mở được đợt và dùng lịch cũ. Liên hệ thiếu có nhãn phù hợp. |

Ca hoàn thành khi app và các thao tác nghiệp vụ tuân theo cùng timestamp, cả luồng tạo cũ lẫn đọc lịch cũ vẫn chạy, và ca thay đổi lịch sau khi ghép CT-03 có đúng thông báo.
