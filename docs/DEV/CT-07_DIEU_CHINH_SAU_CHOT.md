# CT-07 Điều chỉnh báo cáo sau chốt

## Kết quả bàn giao

Điều phối viên phụ trách điều chỉnh bản chốt và tra được người sửa, lý do, thời điểm, giá trị trước và sau. Người xem báo cáo công khai tiếp tục thấy phiên bản đang công bố cho đến khi phiên bản mới được công bố. Ca này dùng schema của [CT-05](CT-05_DONG_DOT_VA_CHOT_BAO_CAO.md) và con trỏ công bố của [CT-06](CT-06_CONG_BO_BAO_CAO.md). [Kế hoạch MVP 08](../MVP/08_KE_HOACH_DOI_CHIEU_VA_BAO_CAO.md)

## Các bước thực hiện

1. **Xác định hai loại điều chỉnh.** Cho sửa ghi chú xử lý nội bộ hoặc ghi chú công khai, và cho yêu cầu tính lại chỉ số có căn cứ từ nguồn nghiệp vụ đã lưu. Giữ lý do bắt buộc trong cả hai loại. Sai dữ liệu nguồn được ghi nhận để xử lý theo quy trình có thẩm quyền. Giao diện điều chỉnh dùng số tính lại từ nguồn, số chỉ tiêu không có ô nhập tay. Luồng này không mở lại đợt, không đổi vé và không tạo hoặc xóa lượt giao.
2. **Ghi phiên bản mới.** Thêm dữ liệu người sửa, thời điểm, loại sửa, lý do, phiên bản trước và mã yêu cầu vào lịch sử phiên bản. `revise_campaign_report` nhận đợt, loại sửa, nội dung sửa, lý do, phiên bản người dùng đang xem và mã yêu cầu. Kiểm tra chủ đợt và trạng thái đã chốt, khóa đợt rồi khóa bản báo cáo. Phiên bản cũ nhận yêu cầu tải lại. Mã yêu cầu đã dùng với cùng dữ liệu trả lại phiên bản đã tạo. Mã trùng nhưng dữ liệu khác bị từ chối. Thay đổi rỗng giữ nguyên số phiên bản.
3. **Tính lại có nguồn đối chiếu.** Dùng quy tắc CT-05 để đọc nguồn cam kết, số xác nhận, số thực chuẩn bị, lượt giao hợp lệ và hồ sơ `NOT_COLLECTED` của đúng đợt. Hiển thị bản xem trước số lệch trước khi lưu. Nếu nguồn vi phạm `đã trao ≤ thực chuẩn bị ≤ xác nhận` hoặc dữ liệu chưa nhất quán, báo nguyên nhân và giữ bản chốt. Sau lưu, phiên bản cũ vẫn đọc được để đối chiếu, nhật ký và phiên bản mới ghi trong cùng giao dịch.
4. **Nối màn điều chỉnh và lịch sử.** Sau chốt, ĐP1 mở **Điều chỉnh báo cáo** để chọn loại sửa, nhập lý do và xác nhận phần chênh lệch. **Lịch sử điều chỉnh** hiển thị theo thứ tự phiên bản, gồm ngày giờ, người sửa, lý do và dữ liệu trước/sau lấy từ hai phiên bản. Đợt lịch sử kiểu MVP tiếp tục xem theo luồng cũ.
5. **Công bố riêng bản đã sửa.** Khi lưu điều chỉnh, cập nhật `current_version` và giữ `published_version`. ĐP1 dùng thao tác công bố của CT-06 để công bố phiên bản mới. RPC công khai trả các trường đã cho phép của phiên bản đang công bố. Thông tin nội bộ về lý do và người sửa dùng trong lịch sử riêng của chủ đợt.

## Kiểm thử và nghiệm thu

| Ca | Tài khoản | Dữ liệu phải thấy |
| --- | --- | --- |
| Sửa ghi chú với lý do | ĐP1 → ĐP1, NH1 | Tạo một phiên bản mới. Lịch sử có người, giờ, lý do và ghi chú trước/sau. NH1 vẫn đọc bản đã công bố trước đó. |
| Công bố lại bản đã sửa | ĐP1 → NH1, NH2 | Cùng dữ liệu công khai của phiên bản mới. Lịch sử nội bộ và ghi chú xử lý không xuất hiện. |
| Tính lại từ nguồn kiểm thử đã đối chiếu | ĐP1 → ĐP1 | Số mới khớp dữ liệu nguồn, bản trước vẫn đọc được và các lượt giao nguồn giữ nguyên. Dữ liệu nguồn không nhất quán bị chặn. |
| Thiếu lý do, sai quyền hoặc vùng dữ liệu lịch sử | ĐP1, ĐP2, NH1 → ĐP1 | Các yêu cầu sai bị từ chối, con trỏ và lịch sử giữ nguyên. |
| Mất phản hồi hoặc hai phiên sửa đồng thời | Hai phiên ĐP1 → ĐP1, NH1 | Gửi lại cùng yêu cầu trả cùng phiên bản. Hai lần sửa từ cùng bản chỉ một lần ghi được. Bản công khai giữ nguyên đến lần công bố tiếp. |

Ca hoàn thành khi đối chiếu được bản trước, bản sau và nguồn số liệu, quyền ghi đã được kiểm tra qua SQL, và ĐP1/NH1 xác nhận được quy trình điều chỉnh rồi công bố trên Android.
