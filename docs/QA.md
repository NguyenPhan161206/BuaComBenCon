# Kiểm tra dự án giao diện

## Kiểm thử công bố lại báo cáo trên Supabase Cloud

Ngày 15/12/2026, kiểm thử đợt giả `QA Nhan suat BB2662` trên máy ảo Android API 37 với APK debug từ `main` tại `c982917`. Ca này kiểm tra sửa ghi chú công khai sau chốt theo [CT-07](DEV/CT-07_DIEU_CHINH_SAU_CHOT.md).

| Bước | Kết quả |
| --- | --- |
| Điều phối viên sửa ghi chú công khai | Supabase lưu bản chốt phiên bản 2 và giữ nguyên chỉ số của phiên bản 1. Cả hai bản đều ghi 1 suất đã trao. |
| Trước khi công bố lại | Phiên bản đang công bố vẫn là 1. Gia đình QA và Nhà hảo tâm QA đều thấy bản 1 trong **Kết quả**, với 1 suất đã trao. |
| Sau khi công bố lại | Cả hai tài khoản đều thấy phiên bản 2, ghi chú mới và 1 suất đã trao trong **Kết quả**. |

## Kiểm thử CT-04 đến CT-07 trên nhánh `tai-ct01-ct03`

Ngày 09/12/2026, Gradle build APK debug và Android Lint chạy thành công. Lint báo 0 lỗi và 437 cảnh báo. Bản SDK thô và 50 ca hồi quy JVM chạy đạt. Bộ giải mã độc lập đọc được QR `BC0013` do app sinh.

Migration `20261209000002_campaign_reports.sql` được kiểm thử cùng các migration CT trước đó trên PostgreSQL QA mới và khi nâng cấp cơ sở dữ liệu đã có dữ liệu. Cả bốn bộ SQL đều đạt.

| Hạng mục | Kết quả kiểm thử SQL |
| --- | --- |
| [CT-04](DEV/CT-04_QUET_QR_GIAO_SUAT.md) | Xác minh giữ nguyên số đã giao, xác nhận qua QR ghi đúng một lượt `QR_SCAN`, mã nhập tay ghi `SHORT_CODE`. Mã sai đợt và mã đã dùng bị từ chối. |
| [CT-05](DEV/CT-05_DONG_DOT_VA_CHOT_BAO_CAO.md) | Bộ số 40 cam kết, 30 xác nhận, 30 chuẩn bị và 28 lượt giao chốt thành 2 suất chưa trao và 1 người không đến nhận. Các hồ sơ còn chờ hết hiệu lực và vé chưa dùng bị thu hồi. Gửi lại giữ một bản chốt. |
| [CT-06](DEV/CT-06_CONG_BO_BAO_CAO.md) | Hai tài khoản nhà hảo tâm thấy cùng phiên bản đã công bố. Bản chốt riêng và ghi chú nội bộ bị chặn. Báo cáo lịch sử `c0` giữ đúng số liệu cũ. |
| [CT-07](DEV/CT-07_DIEU_CHINH_SAU_CHOT.md) | Điều chỉnh thêm phiên bản, giữ bản đang công bố và lưu lý do. Gửi lại cùng yêu cầu trả đúng phiên bản. Phiên bản xem trước cũ và nguồn không nhất quán bị từ chối. |

Trên máy ảo Android API 37 `BuaCom_Report_QA`, APK Gradle đọc QR vé từ camera mô phỏng. Chọn **Chưa giao** giữ vé còn hiệu lực. Quét lại và xác nhận giao lưu đúng một lượt `QR_SCAN` trong Supabase QA.

Điều phối viên đóng đợt thử trên Android và xem phiên bản 1. Người chăm sóc mở đúng đợt trong Lịch sử, thấy trạng thái **Không đến nhận** và vé đã hết hiệu lực. Nhà hảo tâm thấy báo cáo lịch sử và chỉ thấy báo cáo mới sau khi điều phối viên công bố. Sau khi điều phối viên sửa ghi chú, màn lịch sử hiển thị lý do và nội dung trước/sau của phiên bản 2, còn nhà hảo tâm vẫn thấy phiên bản 1 đến lần công bố tiếp theo. Sau lần công bố đó, hai tài khoản nhà hảo tâm cùng thấy phiên bản 2 và ghi chú công khai mới.

Hai phiên điều phối viên gửi yêu cầu đồng thời qua Data API trên một đợt riêng. Chốt và công bố lặp trả cùng bản ghi. Hai điều chỉnh từ cùng một phiên bản chỉ tạo một phiên bản mới, bản đang công bố vẫn giữ nguyên.

Việc kiểm thử dùng Supabase QA cục bộ. Supabase Cloud cần các migration còn thiếu trước khi nghiệm thu tính năng mới trên Cloud.

## Nghiệm thu CT-01 đến CT-03 trên nhánh `tai-ct01-ct03`

Kiểm tra ngày 09/12/2026 sau khi hợp nhất cấu hình Supabase Cloud từ commit `46bbe97`. APK debug kết nối Cloud build thành công. Các ca nghiệp vụ trên Android chạy bằng máy ảo riêng `BuaCom_QA` với Supabase cục bộ và dữ liệu kiểm thử.

| Hạng mục | Kết quả trên Android và Supabase QA |
| --- | --- |
| [CT-01](DEV/CT-01_CAU_HINH_DOT_HO_TRO.md) | Form tạo đợt tải được danh sách tình nguyện viên từ Supabase. Điều phối viên lưu điểm phát mới và Supabase tạo thông báo có đúng địa điểm cho hồ sơ đang hoạt động. |
| [CT-02](DEV/CT-02_DANG_KY_HO_KHONG_DIEN_THOAI.md) | Điều phối viên đăng ký hộ khi để trống điện thoại, nhận mã hẹn và tra lại đúng hồ sơ cùng ghi chú. Cùng hồ sơ được cấp vé. Màn phát suất từ chối mã hẹn, chấp nhận mã vé và lưu trạng thái Đã nhận sau khi tình nguyện viên xác nhận. |
| [CT-03](DEV/CT-03_THONG_BAO_KET_QUA.md) | Người chăm sóc thấy thông báo với điểm phát mới. Mở thông báo đưa tới đúng hồ sơ và lưu thời điểm đọc trong Supabase. Kiểm thử SQL xác nhận tài khoản khác không có quyền đọc hoặc đánh dấu. |

Cả ba bộ kiểm thử SQL đạt trên cơ sở dữ liệu mới và khi nâng cấp từ cơ sở dữ liệu có dữ liệu trước CT. Các migration của đợt này gồm `20261203000001_campaign_schedule.sql`, `20261203000002_assisted_desk.sql`, `20261203000003_notifications.sql` và `20261209000001_complete_schedule_and_desk_lookup.sql`.

Kiểm tra chỉ đọc trên Supabase Cloud cho thấy dự án còn thiếu bảng `notifications` và cột `campaigns.contact_name`. Cần áp dụng các migration còn thiếu rồi chạy lại các ca Android trên Cloud để nghiệm thu môi trường này.

## Nghiệm thu Kế hoạch 01 · Chuẩn bị đợt hỗ trợ (Nhánh `hao-26/11`)

Kiểm tra và nghiệm thu ngày 26/11/2026 trên nhánh `hao-26/11`. Đợt hỗ trợ mẫu `c2` và luồng tạo đợt mới được đối chiếu đáp ứng đầy đủ tiêu chí nghiệm thu của [01_KE_HOACH_DOT_HO_TRO.md](MVP/01_KE_HOACH_DOT_HO_TRO.md).

| Hạng mục kiểm tra | Kết quả | Chi tiết đối chiếu |
| --- | --- | --- |
| **Đợt mẫu `c2` ("Thêm một bữa cơm lành")** | Đạt | `id: c2`, người sở hữu: Điều phối viên (`22222222-2222-2222-2222-222222222222`), tình nguyện viên phụ trách: `33333333-3333-3333-3333-333333333333` trong `campaign_volunteers`. |
| **Chỉ tiêu nguồn đợt `c2`** | Đạt | `confirmed_supply`: 30, `prepared_supply`: 30, `pledged_supply`: 10. Đã kiểm tra ràng buộc `prepared <= confirmed` và tối thiểu 1 suất. |
| **Quản lý tiếp nhận (Đóng/Mở)** | Đạt | Điều phối viên đóng tiếp nhận -> Người chăm sóc thấy "Đã đóng đăng ký" và không thể gửi hồ sơ. Mở lại khi còn hạn -> Nút Đăng ký hoạt động bình thường. |
| **Tạo đợt mới & Phân công tình nguyện viên** | Đạt | Bổ sung migration `20261126000001_assign_campaign_volunteer.sql` và hỗ trợ gán tình nguyện viên khi tạo đợt mới qua `create_campaign`. |
| **Kiểm thử logic nghiệp vụ (`DomainChecks`)** | 29/29 Đạt | 29/29 ca kiểm tra nghiệp vụ và ca biên đạt trên JVM. |

### Thông số bàn giao cho Kế hoạch 02 (`02_KE_HOACH_GUI_HO_SO.md`)
* `campaign_id`: `c2`
* `coordinator_id`: `22222222-2222-2222-2222-222222222222`
* `volunteer_id`: `33333333-3333-3333-3333-333333333333`
* `confirmed_supply`: 30
* `prepared_supply`: 30
* `is_registration_open`: `true`
* Điểm phát: Điểm An Tâm (mẫu)

## Nghiệm thu Kế hoạch 02 · Gửi hồ sơ đăng ký (Nhánh `hao-26/11`)

Kiểm tra và nghiệm thu ngày 26/11/2026 trên nhánh `hao-26/11`. Luồng gửi hồ sơ đăng ký của Người chăm sóc và Đăng ký hộ của Điều phối viên đã được nghiệm thu đầy đủ theo [02_KE_HOACH_GUI_HO_SO.md](MVP/02_KE_HOACH_GUI_HO_SO.md).

| Hạng mục kiểm tra | Kết quả | Chi tiết đối chiếu |
| --- | --- | --- |
| **Tự đăng ký của Người chăm sóc** | Đạt | Form kiểm tra hợp lệ: Tên >= 2 ký tự, SĐT chuẩn 10 số, checkbox đồng ý (`consent`). Sau khi gửi, hồ sơ tạo mới ở trạng thái `PENDING`, `is_approved` để trống, chưa cấp vé. |
| **Đăng ký hộ & Bổ sung thông tin** | Đạt | Điều phối viên đăng ký hộ (`is_assisted = true`), hỗ trợ cờ thiếu thông tin (`is_complete = false`). Thao tác bổ sung thông tin (`completeRegistration`) cập nhật cờ và ghi chú thành công. |
| **Đối chiếu trùng danh tính** | Đạt | Chặn đăng ký tự thân trùng lặp; chặn trùng lặp qua lại giữa kênh tự đăng ký và đăng ký hộ theo số điện thoại người nhận. |
| **Ca biên đóng đợt / hết hạn** | Đạt | Khi đợt đóng tiếp nhận, server và client chặn gửi hồ sơ mới với thông báo lỗi rõ ràng. Mở lại đợt cho phép đăng ký bình thường. |
| **Kiểm thử logic nghiệp vụ (`DomainChecks`)** | 33/33 Đạt | 33/33 ca kiểm tra bao gồm cả luồng tự đăng ký, đăng ký hộ, bổ sung và đối chiếu trùng đạt trên JVM. |

### Thông số bàn giao cho Kế hoạch 03 (`03_KE_HOACH_XET_VA_PHAN_BO.md`)
* `campaign_id`: `c2` ("Thêm một bữa cơm lành")
* `registration_id` mẫu hợp lệ: `R0036` (hoặc hồ sơ mới tạo) ở trạng thái `PENDING`
* `is_approved`: `null` (Chờ điều phối viên xét duyệt điều kiện)
* `tickets`: Chưa cấp vé (Sẽ được cấp sau khi xét đạt và chạy phân bổ)

## Nghiệm thu Kế hoạch 03 · Xét duyệt và phân bổ (Nhánh `hao-26/11`)

Kiểm tra và nghiệm thu ngày 26/11/2026 trên nhánh `hao-26/11`. Luồng xét duyệt điều kiện, phân bổ lần đầu và cấp lại từ danh sách chờ của Điều phối viên đã được nghiệm thu đầy đủ theo [03_KE_HOACH_XET_VA_PHAN_BO.md](MVP/03_KE_HOACH_XET_VA_PHAN_BO.md).

| Hạng mục kiểm tra | Kết quả | Chi tiết đối chiếu |
| --- | --- | --- |
| **Xét duyệt điều kiện (`review`)** | Đạt | Chặn xét đạt hồ sơ thiếu thông tin; hồ sơ không đạt chuyển `REJECTED`; hồ sơ đạt trước phân bổ giữ `PENDING` (chờ mốc giờ); hồ sơ đạt sau phân bổ tự động vào danh sách chờ `WAITING`. |
| **Phân bổ lần đầu (`allocateCampaign`)** | Đạt | Cấp tối đa theo `confirmed_supply`. Các hồ sơ trong giới hạn chuyển `ALLOCATED` và gắn vé nhận. Hồ sơ vượt giới hạn chuyển `WAITING`. Đánh dấu `campaign.allocated = true`. |
| **Hủy và cấp lại từ hàng chờ (`reallocateMeal`)** | Đạt | Khi người chăm sóc hủy suất (`CANCELLED`), suất trống được giải phóng; Điều phối viên cấp lại suất cho hồ sơ đầu hàng chờ; tổng suất đang giữ không vượt quá số xác nhận; từ chối cấp lại khi hết suất trống. |
| **Bảo vệ chỉ tiêu nguồn** | Đạt | Tổng số suất `ALLOCATED` + `RECEIVED` luôn nhỏ hơn hoặc bằng `confirmed_supply`. |
| **Kiểm thử logic nghiệp vụ (`DomainChecks`)** | 43/43 Đạt | Toàn bộ 43 ca kiểm thử logic bao gồm xét duyệt, phân bổ, hàng chờ và cấp lại đạt trên JVM. |

### Thông số bàn giao cho Kế hoạch 04 (`04_KE_HOACH_XEM_MA_NHAN.md`)
* `campaign_id`: `c2` ("Thêm một bữa cơm lành")
* Hồ sơ mẫu chính đã được cấp suất: trạng thái `ALLOCATED`
* Mã nhận suất (`ticket_code`): định dạng ngắn `BC...` (hoặc `BC0013`) có mã QR tương ứng
* Sẵn sàng để Người chăm sóc mở màn xem mã nhận, hướng dẫn điểm phát và thử luồng hủy suất ở bước 04.

## Nhánh MVC và Supabase

| Hạng mục | Kết quả |
| --- | --- |
| Gradle `:app:assembleDebug :app:lintDebug` | Build debug thành công. Lint có 0 lỗi và 339 cảnh báo. |
| Demo và XML | 18/18 ca nghiệp vụ, OpenCV đọc đúng `BC0013`, layoutlib dựng 32/32 cấu hình. |
| Supabase local | CLI 3.3.0 và PostgreSQL 17 áp dụng migration và seed. Bộ SQL chạy qua cả các ca quyền, hạn, thứ tự, cấp lại và 35 hồ sơ cho 30 suất. |
| Auth và Mailpit | Bốn tài khoản mẫu đăng nhập đúng vai trò. Tài khoản thử mới nhận mã xác nhận và mã khôi phục trong Mailpit, đổi mật khẩu rồi đăng nhập lại qua API. |
| Các luồng qua Data API | Gửi, xét, cấp suất và đọc vé theo tài khoản. Cam kết của nhà hảo tâm giữ nguyên chỉ tiêu xác nhận. |
| Repository Kotlin kết nối thật | Chạy từ JVM kiểm thử, nạp dữ liệu đúng cho bốn vai trò trên stack Supabase local. |
| Giao dịch đồng thời | Hai yêu cầu cùng mã chỉ tạo một lượt giao. Hai mã tranh suất thực chuẩn bị cuối, hai yêu cầu cấp lại tranh suất cuối, và hủy khi đang phát đều giữ đúng số suất. |
| Android emulator | Chưa hoàn tất lượt thử APK. AVD API 36 chạy chế độ phần mềm kết nối ADB nhưng chưa báo hoàn tất khởi động. |

APK Gradle của lần kiểm tra có SHA-256
`28691cb03f91ff39041481ef01472056fb77553017fa1d9ba869c15ff3579bd6`.
Ảnh và APK được lưu trong Git từ bản demo trước là mốc lịch sử.

## Bản Kotlin và XML

| Hạng mục | Kết quả |
| --- | --- |
| Gradle `:app:assembleDebug :app:lintDebug` | Thành công. Kotlin biên dịch, tác vụ Java báo `NO-SOURCE`. Lint có 0 lỗi và 330 cảnh báo. |
| Build bằng Android SDK | Thành công. APK trong `apk/` có chữ ký v2/v3 và cùng chứng chỉ debug với APK trước. |
| Nghiệp vụ và QR | 18/18 ca kiểm tra cục bộ đạt. OpenCV đọc đúng mã mẫu `BC0013`. |
| Giao diện qua layoutlib | 32 cấu hình đạt, bao gồm 5 trạng thái vé nhận. Cả 64 cặp ảnh trước và sau khi chuyển Kotlin trùng từng pixel. |
| Chạy trên Android | Chưa kiểm tra bản Kotlin qua Android Studio Run, emulator hoặc điện thoại thật. |

## Bản chuyển bố cục sang XML

| Hạng mục | Kết quả |
| --- | --- |
| Build Android SDK và chữ ký APK | AAPT2, Java, DEX và chữ ký v2/v3 đạt. APK trong `apk/` dùng cùng chứng chỉ debug với APK đã có. |
| Kiểm tra nghiệp vụ cục bộ | 18/18 kiểm tra `DemoStore` đạt. OpenCV giải mã đúng `BC0013` từ QR mẫu. |
| So sánh với trạng thái trước chuyển đổi | 32 cấu hình layoutlib, gồm cả bốn vai trò, các trạng thái nhận suất, màn nhỏ, chữ 130% và chế độ ngang. Cả 64 cặp ảnh đầu và cuối vùng cuộn trùng từng pixel. |
| Kiểm tra trên Android | Chưa xác nhận chạy bản cập nhật qua Android Studio, emulator hoặc thiết bị thật. |

## Kiểm tra giao diện gốc

Kiểm tra ngày 19/11/2026. Phân biệt rõ kết quả biên dịch, dựng giao diện trên máy chủ và chạy trên thiết bị.

| Hạng mục | Kết quả |
| --- | --- |
| AAPT2 compile/link toàn bộ XML và manifest | Đạt |
| Biên dịch Java 11 trên Android API 36 | Đạt |
| D8 và đóng gói APK debug | Đạt |
| Xác minh chữ ký APK bằng apksigner | Đạt, v2/v3 |
| Package và launcher | `vn.edu.buacombencon`, `MainActivity` |
| Android tối thiểu / target | API 26 / 36 |
| Kiểm tra hành vi của DemoStore | 18 kiểm tra đạt; xem `qa/domain-checks.log` |
| Mã QR của bộ mã hóa native | Bộ giải mã OpenCV đọc lại đúng `BC0013` |
| Ảnh giao diện native | 19 cấu hình từ cùng Java/XML qua Android Studio layoutlib; mỗi cấu hình có ảnh đầu và cuối vùng cuộn |
| Màn hình nhỏ / chữ lớn / ngang | 320×740dp, 393×852dp, cỡ chữ 130%, 852×393dp |
| Gradle assembleDebug trong phiên thực thi | Chưa chạy được vì môi trường không cho tạo socket khóa của Gradle; APK được build bằng công cụ SDK trực tiếp |
| Android Studio Gradle Sync và Run | Chưa xác nhận qua IDE |
| Cài APK và tương tác trên emulator/điện thoại | Chưa thực hiện vì ADB bị chặn tạo socket |

Các kiểm tra hành vi bao gồm đăng ký đóng/mở, không tự cấp suất khi mới gửi, chặn đăng ký trùng, cấp dựa trên số xác nhận, bảo toàn danh sách chờ khi đủ suất, cấp lại sau hủy, mã sai đợt, mã không tồn tại, mã đã dùng, chưa đến ngày phát, giới hạn số thực chuẩn bị, lưu trạng thái sau tái tạo kho dữ liệu, cam kết không tự đổi số xác nhận và giữ số suất chưa trao trong báo cáo.

Ảnh được dựng từ chính View/XML của ứng dụng bằng Android Studio layoutlib; không phải bản HTML và không phải ảnh chụp emulator. Bộ kiểm tra cung cấp Context/SharedPreferences và bộ điều phối Back giả lập trên máy chủ để dựng View. Nó không xác minh vòng đời Android thật, bàn phím, quyền, camera hoặc cử chỉ hệ thống. Những phần đó cần kiểm tra trên thiết bị.

## Ảnh giao diện

| Màn | Ảnh đầu | Ảnh sau cuộn |
| --- | --- | --- |
| Trang chủ gia đình | [Xem](qa/01-home.png) | [Xem](qa/01-home-bottom.png) |
| Chi tiết đợt | [Xem](qa/02-detail.png) | [Xem](qa/02-detail-bottom.png) |
| Đăng ký nhận suất | [Xem](qa/03-form.png) | [Xem](qa/03-form-bottom.png) |
| Đăng ký của tôi | [Xem](qa/04-registrations.png) | [Xem](qa/04-registrations-bottom.png) |
| Mã nhận suất | [Xem](qa/05-ticket.png) | [Xem](qa/05-ticket-bottom.png) |
| Tổng quan điều phối | [Xem](qa/06-coordinator.png) | [Xem](qa/06-coordinator-bottom.png) |
| Quản lý đợt | [Xem](qa/07-manage.png) | [Xem](qa/07-manage-bottom.png) |
| Tạo đợt | [Xem](qa/08-create.png) | [Xem](qa/08-create-bottom.png) |
| Đăng ký hộ | [Xem](qa/09-assisted.png) | [Xem](qa/09-assisted-bottom.png) |
| Phát suất | [Xem](qa/10-volunteer.png) | [Xem](qa/10-volunteer-bottom.png) |
| Danh sách đã trao | [Xem](qa/11-handed-over.png) | [Xem](qa/11-handed-over-bottom.png) |
| Nhà hảo tâm | [Xem](qa/12-donor.png) | [Xem](qa/12-donor-bottom.png) |
| Biểu mẫu đồng hành | [Xem](qa/13-pledge.png) | [Xem](qa/13-pledge-bottom.png) |
| Báo cáo tổng hợp | [Xem](qa/14-report.png) | [Xem](qa/14-report-bottom.png) |
| Tài khoản | [Xem](qa/15-profile.png) | [Xem](qa/15-profile-bottom.png) |
| Trang chủ 320dp | [Xem](qa/16-home-small.png) | [Xem](qa/16-home-small-bottom.png) |
| Trang chủ chữ 130% | [Xem](qa/17-home-large-text.png) | [Xem](qa/17-home-large-text-bottom.png) |
| Biểu mẫu 320dp chữ 130% | [Xem](qa/18-form-small.png) | [Xem](qa/18-form-small-bottom.png) |
| Chế độ ngang | [Xem](qa/19-landscape.png) | [Xem](qa/19-landscape-bottom.png) |

## Chạy lại kiểm tra

Trên máy hiện tại:

```bash
./tools/qa/check-local.sh
# Thêm toàn bộ ảnh native:
./tools/qa/check-local.sh --render
```

Kiểm tra native dùng layoutlib và trình biên dịch Kotlin có sẵn trong Android Studio. Có thể đặt `STUDIO_DIR`, `ANDROID_HOME`, `JAVA_HOME` và `BCC_KOTLIN_DIR` khi chạy trên máy khác. Đặt `BCC_QA_OUTPUT` để ghi kết quả sang thư mục khác. Giải mã độc lập cần Python có OpenCV (`cv2`).

Android 16 thay đổi cách xử lý Back; mã ứng dụng có đăng ký `OnBackInvokedCallback` từ API 33 và xử lý insets cho system bars/bàn phím. Việc kiểm tra cử chỉ, thanh hệ thống và bàn phím thực tế vẫn cần chạy trên Android. Tham chiếu: [thay đổi Android 16](https://developer.android.com/about/versions/16/behavior-changes-16#predictive-back).
