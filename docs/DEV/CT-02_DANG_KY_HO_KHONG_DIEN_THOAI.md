# CT-02 Đăng ký hộ cho người không có điện thoại

## Kết quả bàn giao

Điều phối viên tạo được hồ sơ hộ, hẹn quay lại đúng bàn và tra được hồ sơ khi người nhận quay lại. Vé chỉ được chuyển sau khi hồ sơ đã cấp suất. Hiện form và RPC `submit_registration` cần số hợp lệ, hai bảng `recipients` và `registrations` đều bắt buộc lưu số điện thoại. [Kế hoạch MVP 02](../MVP/02_KE_HOACH_GUI_HO_SO.md)

## Các bước thực hiện

1. **Mở rộng dữ liệu.** Bổ sung phương thức liên hệ `PHONE` hoặc `DESK_PICKUP`, mã hẹn ngẫu nhiên có tiền tố `HEN-` và ghi chú hẹn cho hồ sơ tại bàn. Đặt ràng buộc duy nhất của mã hẹn theo đợt. Cho phép số điện thoại trống ở dữ liệu người nhận và hồ sơ của nhánh `DESK_PICKUP`. Dùng ràng buộc để nhánh `PHONE` vẫn cần số. Migration mặc định hồ sơ hiện có là `PHONE` và giữ quy tắc chống trùng tên chuẩn hóa kết hợp số điện thoại. Với hồ sơ tại bàn, hai người cùng tên có thể có hai mã hẹn khác nhau.
2. **Thêm RPC riêng cho kênh tại bàn.** `create_assisted_desk_registration` nhận mã đợt, tên, ghi chú hẹn tại bàn, sự đồng ý, cờ đủ thông tin và mã yêu cầu do Android giữ trong bản nháp. Khóa đợt rồi kiểm tra người phụ trách và hạn tiếp nhận như luồng hộ hiện tại. Tạo một hồ sơ `PENDING`, `is_assisted=true`, `user_id=NULL` và mốc đủ thông tin theo cờ đầu vào. Cùng điều phối viên, đợt và mã yêu cầu trả lại hồ sơ cũ khi dữ liệu khớp. Khi mã yêu cầu bị dùng với dữ liệu khác, trả lỗi và giữ bản ghi cũ.
3. **Phân biệt gửi lại và người quay lại.** Với hồ sơ đã nhận, tra bằng đúng mã hẹn trong phạm vi Quản lý đợt rồi mở hồ sơ cũ. Khi tên trùng, hiển thị các hồ sơ tương ứng để điều phối đối chiếu; không tự nối chỉ theo tên. Mã hẹn dùng để tìm hồ sơ tại bàn, khác mã vé dùng ở màn **Phát suất**. Quyền xem bằng RLS giữ nguyên cho hồ sơ hộ chưa có chủ tài khoản.
4. **Nối form và màn quản lý.** Chỉ form **Đăng ký hộ** có lựa chọn **Hẹn tại bàn hỗ trợ**. Khi chọn, hiện hướng dẫn hẹn và ô ghi nhận đồng ý, sau lưu hiển thị mã hẹn. Trong **Quản lý đợt**, hiển thị phương thức liên hệ, mã hẹn và trạng thái. Ánh xạ số điện thoại null thành giá trị trống trong Android. Tái sử dụng luồng bổ sung, xét, phân bổ và xem vé của hồ sơ hộ. Khi đã cấp, ĐP1 đọc mã vé cho người nhận theo thông tin đối chiếu tại bàn.
5. **Kiểm tra dữ liệu và quyền.** Chuẩn bị người trùng tên với hai lượt hẹn khác nhau, hồ sơ điện thoại cũ và tài khoản ngoài phạm vi. Kiểm tra mã hẹn không xuất hiện trong báo cáo, hộp thông báo công khai hay kết quả kiểm tra vé.

## Kiểm thử và nghiệm thu

| Ca | Tài khoản | Dữ liệu phải thấy |
| --- | --- | --- |
| Hẹn tại bàn và đi hết luồng | ĐP1 → người nhận tại bàn → TN1 | Hồ sơ giữ một mã hẹn từ tiếp nhận đến cấp vé. TN1 xác nhận một lượt bằng mã vé và ĐP1 thấy Đã nhận. |
| Mất phản hồi, gửi lại bản nháp | ĐP1 → ĐP1 | Một hồ sơ, một mã hẹn. Gửi lại với đầu vào khác trả lỗi rõ ràng. |
| Hai người trùng tên và người quay lại có mã hẹn | ĐP1 → ĐP1 | Hai người có mã riêng; dùng mã hẹn của người quay lại mở đúng hồ sơ. |
| Bỏ ô đồng ý, hết giờ và tài khoản khác | ĐP1, ĐP2, G1, TN1 | Tạo sai điều kiện bị chặn. ĐP2 và G1 không đọc được hồ sơ tại bàn. TN1 dùng mã hẹn như mã vé bị từ chối. |
| Hồi quy kênh điện thoại | G1 và ĐP1 | Tự đăng ký vẫn yêu cầu điện thoại. Chống trùng chéo hai kênh theo tên và số giữ nguyên. |

Ca hoàn thành khi cùng một hồ sơ tại bàn đi qua đủ tiếp nhận, cấp vé và giao suất trên Android, có bằng chứng đối chiếu đúng quyền cho từng tài khoản.
