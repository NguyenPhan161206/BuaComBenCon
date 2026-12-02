# CT-06 Công bố báo cáo đã chốt

## Kết quả bàn giao

Điều phối viên phụ trách xem trước báo cáo, rồi công bố đúng phiên bản đã xem. Nhà hảo tâm và người chăm sóc xem được báo cáo tổng hợp đã công bố trong **Kết quả**. Yêu cầu đầu vào là schema phiên bản, bản chốt và chặn truy cập bản chốt riêng từ [CT-05](CT-05_DONG_DOT_VA_CHOT_BAO_CAO.md). [Kế hoạch MVP 08](../MVP/08_KE_HOACH_DOI_CHIEU_VA_BAO_CAO.md)

## Các bước thực hiện

1. **Theo dõi phiên bản đang công bố.** Thêm `published_version` có thể trống và trường người, thời điểm công bố lần đầu và gần nhất vào `campaign_reports`. Ràng buộc con trỏ công bố thuộc đúng cặp đợt và phiên bản. Trạng thái **Chưa công bố** tương ứng con trỏ trống. Dữ liệu phiên bản do CT-05 lưu được đọc theo quyền hiện có.
2. **Ghi qua RPC.** `publish_campaign_report(p_campaign_id, p_expected_version)` kiểm tra chủ đợt, khóa cùng thứ tự với CT-05, yêu cầu đợt đã chốt. Chỉ công bố phiên bản hiện hành khớp phiên bản vừa xem trước. Gửi lặp cùng phiên bản trả trạng thái hiện có và giữ thời điểm công bố. Phiên bản đã thay đổi thì yêu cầu tải lại. Ghi người, thời điểm, phiên bản và nhật ký trong một giao dịch.
3. **Dùng đường đọc báo cáo công khai dành cho vai trò nghiệp vụ.** Thêm RPC `list_published_campaign_reports` cho nhà hảo tâm và người chăm sóc đã đăng nhập, trả ID và tên đợt, ngày/bữa, năm chỉ số, số không đến nhận, ghi chú công khai và phiên bản. Lấy dữ liệu từ phiên bản được trỏ bởi `published_version`. Không trả trường ghi chú xử lý nội bộ, hồ sơ, điện thoại, vé hay chi tiết lượt giao. Giữ đường đọc số liệu chủ đợt riêng và rà quyền của `campaign_summary`, bảng `campaigns`, các bảng báo cáo và các RPC cũ để tránh đọc vượt phạm vi.
4. **Giữ báo cáo lịch sử.** Đợt lưu trữ kiểu MVP (`is_archived=true`, `closed_at IS NULL`) vẫn trả báo cáo lịch sử bằng dữ liệu trước migration, có nhãn lịch sử và số đã trao từ `archived_received`. Trả số không đến nhận là chưa có dữ liệu. Giữ các ghi chú tổng hợp lịch sử vốn đã hiển thị trên app trong phạm vi báo cáo cũ. Đợt đóng theo luồng CT-05 đi qua con trỏ công bố.
5. **Đổi đường đọc ở Android.** Với ĐP1, hiện **Xem trước** và **Công bố báo cáo** tại Báo cáo khi có bản chốt. Màn Kết quả của NH/G đọc RPC công khai, có trạng thái trống và làm mới. Khi có bản chỉnh sau chốt theo CT-07, bản công khai đang xem tiếp tục đọc theo con trỏ đã công bố. Ở màn Cam kết, tên đợt của cam kết cũ có thể lấy qua đường đọc metadata tối thiểu của chính cam kết, không cần mở quyền đọc bản chốt.

## Kiểm thử và nghiệm thu

| Ca | Tài khoản | Dữ liệu phải thấy |
| --- | --- | --- |
| Chốt rồi xem trước | ĐP1 → NH1, NH2, G1 | ĐP1 thấy bản chốt. NH1, NH2, G1 chưa thấy đợt trong Kết quả. |
| Công bố đúng phiên bản | ĐP1 → NH1, NH2, G1 | Cùng bộ số của phiên bản đã xem trước và ghi chú công khai. Không lộ chi tiết người nhận hoặc ghi chú nội bộ. |
| Công bố khi chưa chốt, sai quyền hoặc xem bản cũ | ĐP2 hoặc ĐP1 → NH1 | RPC từ chối. Bản công khai không đổi. |
| Nhấn lại Công bố | ĐP1 → NH1, ĐP1 | Vẫn một báo cáo cho đợt, cùng phiên bản và thời điểm công bố. |
| Đọc trực tiếp ngoài quyền và hồi quy lịch sử | NH1, G1, ĐP2 | Đọc qua đường API cũ không trả bản chốt riêng. `c0` vẫn có 40 / 30 / 30 / 28 / 2. |

Ca hoàn thành khi kiểm tra trước và sau công bố trên hai tài khoản nhà hảo tâm và kiểm tra quyền trực tiếp ở Supabase đạt. Bàn giao hợp đồng công bố theo phiên bản cho CT-07.
