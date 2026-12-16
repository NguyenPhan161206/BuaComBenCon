# Báo cáo phân công và đóng góp · Bữa Cơm Bên Con

**Ngày đối chiếu** 16/12/2026. Mốc `main` trên GitHub trước khi thêm báo cáo là `36188a1`.

## Thành viên và phạm vi phụ trách

Phân công lấy từ [kế hoạch dự án, mục 3 và mục 9–13](KE_HOACH_PHAN_CONG_DU_AN.md). Phần thực hiện được đối chiếu với tác giả và nội dung từng commit trên các nhánh GitHub. Thống kê đếm mỗi commit một lần, bỏ merge commit và gộp hai tên tác giả của Nguyên theo cùng định danh Git. Các commit tài liệu và thiết lập cũng được tính vào thống kê.

| Thành viên | Tên tác giả Git | Mảng phụ trách theo kế hoạch | Commit trên `main` | Commit trên các nhánh GitHub |
| --- | --- | --- | ---: | ---: |
| **Nguyên** | `NguyenPhan161206`, `Nguyen Phan` | Trưởng nhóm, đặc tả, nghiệp vụ lõi và tích hợp | 11 | 12 |
| **Như** | `wingnhuu` | Android cho người chăm sóc và lớp kết nối API dùng chung | 3 | 3 |
| **Tài** | `Tai Vo` | Backend, phân quyền, đợt hỗ trợ, thông báo, báo cáo và triển khai | 9 | 9 |
| **Duy** | `Phúc Duy` | Android cho điều phối viên, tình nguyện viên và nhà hảo tâm | 4 | 4 |
| **Hào** | `Quang Hao` | Cơ sở dữ liệu, dữ liệu mẫu và kiểm thử tích hợp | 12 | 12 |
| **Tổng** | | | **39** | **40** |

## Công việc đã thực hiện theo thành viên

### Nguyên · Khởi tạo Android, nghiệp vụ lõi và tích hợp

- **Khởi tạo dự án và chuẩn hóa Android.** Đưa bản Android ban đầu, dữ liệu trình diễn và kế hoạch nhóm vào repo (`c5ce4a1`). Chuyển mã ứng dụng sang Kotlin, duy trì giao diện XML và bổ sung đặc tả MVP (`9cc9804`). Đề xuất kiến trúc MVC và Supabase (`d76ea93`). [Đặc tả yêu cầu](DAC_TA_YEU_CAU_BUA_COM_BEN_CON.md)
- **Tích hợp nghiệp vụ nhận suất.** Hoàn thiện lớp kết nối Supabase và gia cố xử lý hồ sơ, xếp theo mốc đủ thông tin, giới hạn phân bổ, kiểm tra mã và xác nhận giao. Đồng thời cập nhật RPC, quyền truy cập, dữ liệu mẫu, mẫu email và bộ kiểm thử SQL (`94e2d12`). Sửa tương thích khi tạo đợt sau khi ghép phần của Hào (`cad0f35`) và sửa xét duyệt, thứ tự phân bổ cùng trạng thái lưu trong demo (`433df73`). [Bộ SQL nghiệp vụ](../supabase/tests/01_business_rules_test.sql)
- **Điều phối bàn giao.** Ghép phần tài khoản và cam kết của Duy (`6e4c603`), ghép tài liệu bàn giao Supabase và Android Studio (`91f0b1b`), lập checklist kiểm thử tay (`9a19a8b`) và tổ chức các kế hoạch MVP, CT (`02f153f`). Commit bàn giao `19b3c5e` nằm trên nhánh `qnhu-24/11` và do Nguyên đứng tên tác giả Git. [Checklist kiểm thử tay](KE_HOACH_KIEM_THU_TAY.md)
- **Cấp và quản lý tài khoản.** Bổ sung màn quản lý tài khoản, Edge Function, migration và bộ SQL cho quy trình điều phối viên cấp, kích hoạt và quản lý tài khoản (`c117715`). Tính năng này hiện trên `origin/nguyen-11/12` và chưa được tích hợp vào `main` tại mốc báo cáo.

### Như · Kiến trúc Android và nền tảng Supabase

- **Tách lớp Android.** Chia `MainActivity` thành các controller theo vai trò, đưa mô hình nghiệp vụ và lớp truy cập dữ liệu về các package riêng, bổ sung repository demo (`b5e873b`). Đây là nền tảng để các thành viên tiếp tục sửa từng màn hình và kết nối dữ liệu.
- **Dựng backend Supabase ban đầu.** Thêm schema PostgreSQL, chính sách RLS, RPC, dữ liệu seed và bộ SQL nghiệp vụ đầu tiên (`40c11ef`). Phần tích hợp sau đó được Nguyên gia cố trong `94e2d12`. [Schema ban đầu](../supabase/migrations/20261124000001_initial_schema.sql)
- **Kết nối Android với Supabase.** Bổ sung repository từ xa, mô hình dữ liệu trao đổi, cấu hình build và hướng dẫn triển khai (`a18f483`). Ba commit do Như đứng tên đều nằm trong lịch sử `main`. [Hướng dẫn Supabase](HUONG_DAN_TRIEN_KHAI_SUPABASE.md)

### Tài · Tính năng CT, kết nối Cloud và hoàn thiện báo cáo

- **CT-01–03.** Thêm cấu hình lịch, địa điểm và đầu mối phát suất. Làm đăng ký hộ không cần điện thoại với mã hẹn, tra cứu tại bàn và hộp thông báo trong ứng dụng. Công việc bao gồm migration, RPC, giao diện và kiểm thử SQL (`0f9e4b8`, `fa9b3a5`). [Bộ SQL lịch, đăng ký hộ và thông báo](../supabase/tests/03_schedule_desk_notifications_test.sql)
- **CT-04–07.** Tích hợp camera đọc QR vào luồng phát suất. Làm quy trình đóng đợt, thu hồi vé chưa dùng, chốt số liệu, công bố và lưu lịch sử sửa báo cáo theo phiên bản. Bổ sung migration và SQL kiểm thử các bước này (`aed6b31`). [Migration báo cáo](../supabase/migrations/20261209000002_campaign_reports.sql)
- **Cloud, phiên và truy xuất báo cáo.** Chuyển luồng Android chính sang Supabase Cloud (`46bbe97`), thêm thử lại khi tải báo cáo chậm (`72607f7`) và sửa khôi phục phiên, đổi tài khoản (`85b9b89`). Tiếp tục sửa tải dữ liệu và hiển thị đợt cho nhà hảo tâm (`02e9b19`), hoàn thiện xem và sửa báo cáo theo từng đợt (`c982917`), rồi ghi kết quả thử công bố lại trên Cloud (`36188a1`). [QA của dự án](QA.md)

### Duy · Tài khoản Android, cam kết nhà hảo tâm và nguồn suất

- **Tài khoản và phiên.** Làm màn đăng nhập, lưu và khôi phục phiên có mã hóa, kết nối chỉnh sửa tên và số điện thoại với Supabase (`7fbbda0`). [Lưu phiên Android](../app/src/main/kotlin/vn/edu/buacombencon/data/remote/SessionStorage.kt)
- **Cam kết và duyệt nguồn.** Làm danh sách cam kết cho nhà hảo tâm và khu vực điều phối viên duyệt, xác nhận một phần hoặc từ chối. Bổ sung cập nhật số suất tự chuẩn bị và số thực chuẩn bị (`7c14285`). [Màn duyệt cam kết](../app/src/main/kotlin/vn/edu/buacombencon/ui/coordinator/CommitmentReviewSection.kt)
- **Migration và kiểm thử SQL.** Thêm cập nhật hồ sơ cùng nghiệp vụ xác nhận cam kết và tính lại nguồn (`1b572a3`). Sửa đồng bộ số suất tự chuẩn bị khi tạo đợt (`dc43b4c`). [Bộ SQL tài khoản và cam kết](../supabase/tests/02_profile_and_commitment_review_test.sql)

### Hào · Đợt hỗ trợ, tiếp nhận hồ sơ, phân bổ và QA

- **MVP 01.** Chuẩn bị dữ liệu thử cho đợt `c2`, kiểm tra quy tắc số suất xác nhận và thực chuẩn bị. Hoàn thiện tạo đợt, phân công tình nguyện viên và migration tương ứng (`1cee08e`, `42b848e`, `a9e685c`). Bổ sung ca biên và kết quả bàn giao (`b0a5d75`, `7532f3f`). [Migration phân công tình nguyện viên](../supabase/migrations/20261126000001_assign_campaign_volunteer.sql)
- **MVP 02.** Làm kiểm tra đầu vào, đối chiếu trùng cho tự đăng ký, giao diện đăng ký hộ và bổ sung thông tin. Bổ sung ca thử trùng, thiếu thông tin, đóng tiếp nhận và tài liệu bàn giao (`48060b1`, `c8d692a`, `6093747`, `f421a63`). [Kế hoạch đăng ký hồ sơ](MVP/02_KE_HOACH_GUI_HO_SO.md)
- **MVP 03.** Làm xét điều kiện, phân bổ lần đầu, hàng chờ và cấp lại trong luồng điều phối và mô hình demo. Bổ sung kiểm thử giới hạn nguồn, thứ tự hàng chờ, ca biên cấp lại và kết quả QA (`838b060`, `488f777`, `e8511f4`). [Kế hoạch xét và phân bổ](MVP/03_KE_HOACH_XET_VA_PHAN_BO.md)

## Đầu mối theo tính năng

| Tính năng | Các phần đóng góp đã đối chiếu |
| --- | --- |
| Kiến trúc và tích hợp | Nguyên khởi tạo Android và ghép nghiệp vụ. Như tách controller, dựng Supabase và kết nối repository. |
| Tài khoản | Duy làm màn xác thực và lưu phiên. Tài sửa luồng Cloud, khôi phục phiên và đổi tài khoản. Nguyên có nhánh riêng cho cấp tài khoản. |
| Đợt hỗ trợ và đăng ký | Hào làm MVP 01–02. Như và Nguyên xây dựng và gia cố RPC nền. Tài mở rộng lịch, đăng ký tại bàn và thông báo. |
| Xét, phân bổ, vé và giao nhận | Hào làm MVP 03 trên Android/demo và kiểm thử. Như và Nguyên có các phần RPC nền và các ràng buộc phân bổ. Tài tích hợp quét QR trên Android. |
| Cam kết, nguồn và báo cáo | Duy làm cam kết, duyệt và tổng hợp nguồn. Tài làm đóng đợt, công bố, chỉnh sửa và lịch sử báo cáo. |

Các thay đổi giao diện trong workspace thử nghiệm có phần chưa commit nên chưa có tác giả Git để quy về thành viên. Kế hoạch có các mục vận hành như backup và phục hồi, còn báo cáo này ghi những đầu việc có bằng chứng trong lịch sử đã đối chiếu. Kết quả thực thi theo môi trường được ghi trong [báo cáo kiểm thử](BAO_CAO_KIEM_THU.md).
