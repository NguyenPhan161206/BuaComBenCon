# Kế hoạch phát triển sau MVP

Bảy tài liệu này dùng để giao việc theo mã ca trong [checklist kiểm thử tay](../KE_HOACH_KIEM_THU_TAY.md#phạm-vi-nghiệm-thu-theo-kế-hoạch-0108-còn-chờ-tính-năng). Yêu cầu và luồng gốc nằm trong [bộ kế hoạch MVP](../MVP/01_KE_HOACH_DOT_HO_TRO.md#thứ-tự-thực-hiện-bộ-kế-hoạch).

| Ca | Đầu ra | Thứ tự tích hợp |
| --- | --- | --- |
| [CT-01](CT-01_CAU_HINH_DOT_HO_TRO.md) | Cấu hình lịch, điểm phát và đầu mối hỗ trợ | Độc lập. Chốt hợp đồng sự kiện thay đổi đợt trước khi tích hợp với CT-03. |
| [CT-02](CT-02_DANG_KY_HO_KHONG_DIEN_THOAI.md) | Đăng ký hộ và hẹn nhận kết quả tại bàn | Độc lập. Hồ sơ không có tài khoản sở hữu được theo dõi tại bàn hỗ trợ. |
| [CT-03](CT-03_THONG_BAO_KET_QUA.md) | Hộp thông báo kết quả và thay đổi lịch | Có thể làm phần kết quả trước. Kiểm tra ca thay đổi lịch sau khi ghép CT-01. |
| [CT-04](CT-04_QUET_QR_GIAO_SUAT.md) | Quét QR và chuyển vào luồng xác nhận giao hiện có | Độc lập. Khi ghép với CT-05, chạy lại ca vé bị thu hồi. |
| [CT-05](CT-05_DONG_DOT_VA_CHOT_BAO_CAO.md) | Đóng đợt, phân loại hồ sơ và tạo bản chốt | Cung cấp dữ liệu và trạng thái cho CT-06, CT-07. |
| [CT-06](CT-06_CONG_BO_BAO_CAO.md) | Công bố báo cáo và giới hạn dữ liệu đọc | Sau CT-05. |
| [CT-07](CT-07_DIEU_CHINH_SAU_CHOT.md) | Sửa bản chốt theo phiên bản và lưu lịch sử | Sau CT-06. |

Các quyết định mới trong từng ca là phương án triển khai đề xuất cho đợt phát triển này. Trước khi nhận ca, kiểm tra nhánh đang làm và chọn mã migration mới theo thứ tự tích hợp thực tế. Giữ tương thích dữ liệu đã tạo trên MVP. Với thay đổi Supabase, nghiệm thu cả database mới lẫn database đã có seed và dữ liệu thử trước migration. Chạy trên môi trường kiểm thử với dữ liệu giả.

Khi giao kết quả mỗi ca, ghi mã commit, migration, thiết bị, kết quả kiểm thử và bằng chứng đối chiếu giữa tài khoản. Đánh dấu ca tương ứng trong checklist khi đã thử trên Android với Supabase local. Các ca cập nhật lịch, quyền đọc hoặc trạng thái hồ sơ cần chạy lại luồng đăng ký → cấp suất → giao suất thuộc phạm vi ảnh hưởng.

## Kiểm tra trước khi bàn giao

1. Áp dụng migration mới trên stack Supabase local dùng cho kiểm thử. Chạy hai bộ SQL hiện có với `psql -X -v ON_ERROR_STOP=1`, rồi chạy bộ SQL của ca nếu ca thêm RPC, thay quyền hoặc ràng buộc dữ liệu. Ca đổi quyền phải thử bằng token tài khoản thật của vai trò cần đối chiếu hoặc mô phỏng đúng vai trò và `auth.uid()` trong SQL.
2. Chạy `./gradlew :app:assembleDebug :app:lintDebug`. Chạy kiểm tra nghiệp vụ demo bằng `BCC_QA_OUTPUT=/tmp/bcc-dev-qa ./tools/qa/check-local.sh` để lưu kết quả riêng.
3. Dùng tài khoản, fixture và thứ tự vai trò từ checklist. Ghi mã dữ liệu thử, giá trị thực tế ứng với từng dòng nghiệm thu và các ca hồi quy đã chạy. [Hướng dẫn Supabase local](../HUONG_DAN_TRIEN_KHAI_SUPABASE.md) · [Checklist kiểm thử tay](../KE_HOACH_KIEM_THU_TAY.md)
