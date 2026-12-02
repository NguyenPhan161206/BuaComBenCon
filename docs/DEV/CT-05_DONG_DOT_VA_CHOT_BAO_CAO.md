# CT-05 Đóng đợt và chốt báo cáo

## Kết quả bàn giao

Sau giờ phát, điều phối viên phụ trách đóng đợt và xem bản chốt riêng trong app. Người chăm sóc thấy kết quả cuối của hồ sơ. Bản MVP đã có `is_archived`, số lịch sử `archived_received` và RPC `campaign_summary` cho báo cáo. Đây là ca nền cho [CT-06](CT-06_CONG_BO_BAO_CAO.md) và [CT-07](CT-07_DIEU_CHINH_SAU_CHOT.md). [Kế hoạch MVP 08](../MVP/08_KE_HOACH_DOI_CHIEU_VA_BAO_CAO.md)

## Các bước thực hiện

1. **Bổ sung migration.** Thêm `campaigns.closed_at` cho đợt đóng theo luồng mới. Mở rộng ràng buộc trạng thái hồ sơ với `NOT_COLLECTED` và `EXPIRED`. Thêm `campaign_reports` với khóa `campaign_id`, người chốt và `current_version`. Thêm `campaign_report_versions` với khóa `(campaign_id, version)`, năm chỉ số, số người không đến nhận, ghi chú xử lý nội bộ, ghi chú công khai tùy chọn, nguồn tính, người và thời điểm tạo. Phiên bản chốt đầu tiên là 1. Các ca sau chỉ thêm bản ghi phiên bản. Chặn ghi trực tiếp từ tài khoản app.
2. **Tạo bản xem trước và RPC chốt.** Dùng chung công thức trong nội bộ server để xem trước và chốt. `close_campaign(p_campaign_id, p_disposition_note, p_public_note)` kiểm tra quyền sở hữu rồi khóa dòng đợt. RPC kiểm tra giờ server đã đến `pickup_ends_at`, khóa trước khi đọc lượt giao, và trả bản chốt cũ nếu gửi lại sau lần thành công. Với suất chưa trao lớn hơn 0, yêu cầu ghi chú xử lý. Ghi chú công khai là trường riêng để người phụ trách có thể xem lại trước khi công bố.
3. **Cập nhật trong cùng giao dịch.** Đếm `handovers` đã lưu, đổi `ALLOCATED` chưa nhận thành `NOT_COLLECTED`, đổi `WAITING` và `PENDING` thành `EXPIRED`, thu hồi vé chưa dùng của các hồ sơ kết thúc. Giữ `RECEIVED`, `REJECTED`, `CANCELLED` và vé đã dùng. Năm chỉ số lấy từ cam kết, xác nhận, thực chuẩn bị, lượt giao hợp lệ và thực chuẩn bị trừ đã trao. Đếm riêng hồ sơ `NOT_COLLECTED`. Lưu phiên bản 1, ghi nhật ký, đặt `closed_at`, `is_archived=true` và đóng tiếp nhận trong cùng giao dịch.
4. **Khóa đường ghi sau đóng.** Rà lại các RPC đang dùng `lock_campaign` và các ngoại lệ như `confirm_handover`, phân công TNV nếu có đường ghi ngoài khóa. Dùng cùng khóa theo đợt và kiểm tra đóng trước khi ghi mới. Đối chiếu lại lượt giao đã ghi có thể trả kết quả cũ, số liệu giữ nguyên. Giao, đăng ký, bổ sung, hủy, xét, phân bổ, cấp lại, sửa nguồn hoặc xét cam kết sau đóng đều dừng.
5. **Nối màn hình và giới hạn đọc ngay từ CT-05.** ĐP1 thấy **Đối chiếu cuối đợt**, bản xem trước và sau lưu là **Đã đối chiếu**. G1 thấy hai trạng thái mới trong Lịch sử và vé mất hiệu lực. TN1 không còn thao tác phát ở đợt đã đóng. Chỉ chủ đợt đọc bản chốt mới. Chặn cả đường `campaign_summary` và đường đọc bảng đợt đối với người ngoài phạm vi của đợt đã đóng theo luồng mới. Giữ lịch sử cá nhân bằng đường đọc metadata đợt tối thiểu theo chính hồ sơ sở hữu, không trả số liệu bản chốt. Kiểm tra fallback Android khi đợt không còn trong danh sách hoạt động.
6. **Giữ đợt lưu trữ trước migration.** Dùng `is_archived=true` và `closed_at IS NULL` để nhận diện đợt lịch sử. Báo cáo lịch sử tiếp tục đọc số đã trao cũ từ `archived_received`. Đợt lịch sử không bị chốt lại qua RPC mới. Thử riêng seed `c0` cả khi database mới lẫn khi nâng cấp dữ liệu đã có.

## Kiểm thử và nghiệm thu

| Ca | Tài khoản | Dữ liệu phải thấy |
| --- | --- | --- |
| Chốt đúng số sau khung phát | ĐP1 → G1, TN1 | Bộ thử 40 cam kết / 30 xác nhận / 30 chuẩn bị / 29 đã cấp / 28 giao cho kết quả 2 chưa trao và 1 không đến. Chủ hồ sơ thấy đúng trạng thái. TN1 không còn phát đợt này. |
| Thiếu ghi chú khi còn dư, chốt quá sớm hoặc sai quyền | ĐP1, ĐP2 → ĐP1 | Server từ chối, trạng thái và vé giữ nguyên, chưa có bản chốt. |
| Gửi lặp và giao đồng thời | Hai phiên ĐP1, TN1 → ĐP1 | Một bản chốt. Lượt giao đủ điều kiện đã lưu trước chốt được tính một lần. Sau chốt không thêm lượt. |
| Quyền đọc bản chốt chưa công bố | ĐP1 → ĐP2, NH1, G1 | Chỉ ĐP1 đọc bản chốt. G1 vẫn đọc hồ sơ của mình. Truy cập API bằng tài khoản ngoài phạm vi không trả số hoặc ghi chú bản chốt. |
| Hồi quy đợt lưu trữ và đợt mở | ĐP1, NH1, TN1 | Báo cáo lịch sử giữ số cũ. Các thao tác ở đợt đang mở vẫn chạy. |

Ca hoàn thành khi kiểm tra được chốt, quyền đọc, tính nhất quán khi gửi lặp và hồi quy giao suất bằng Android cùng test SQL. Bàn giao schema và phép thử của phiên bản 1 cho CT-06.
