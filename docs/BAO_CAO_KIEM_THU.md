# Báo cáo kiểm thử · Bữa Cơm Bên Con

**Ngày tổng hợp** 16/12/2026.

## Phiên bản và môi trường

| Lượt kiểm thử | Phiên bản | Kết quả |
| --- | --- | --- |
| Hồi quy tại thời điểm lập báo cáo | `main` GitHub tại `36188a1` | `tools/qa/check-local.sh` hoàn tất, **50/50** ca nghiệp vụ đạt và OpenCV giải mã đúng `BC0013`. |
| Build, lint và dựng giao diện | Workspace cục bộ tại `6186e7b` có thay đổi giao diện chưa commit | Gradle build APK debug thành công, chữ ký APK hợp lệ. Lint ghi **0 lỗi, 392 cảnh báo**, chủ yếu là chuỗi viết trực tiếp trong giao diện. **41/41** cấu hình dựng giao diện đạt. APK mở được màn đăng nhập trên emulator. |
| Android và Supabase QA | Mã từ workspace tại `6186e7b`, build bản QA trỏ đến HTTPS và chứng chỉ kiểm thử | Pixel 10 API 36, camera mô phỏng, tài khoản và dữ liệu thử. Supabase QA cài đủ **10 migration**, dùng Mailpit cho email thử. |
| PostgreSQL và migration | Bộ migration và SQL của lượt kiểm thử cục bộ | **4/4** bộ SQL đạt trên PostgreSQL tạm khi cài mới và khi nâng cấp từ cơ sở dữ liệu đã có dữ liệu mẫu. **4/4** bộ cũng đạt trên một Supabase QA vừa nạp seed. |
| Công bố lại báo cáo trên Cloud | APK từ `c982917`, Android API 37, ghi nhận ngày 15/12/2026 | Biên bản trong repo ghi gia đình và nhà hảo tâm đều thấy bản 1 trước khi công bố lại, rồi thấy bản 2 và ghi chú mới sau khi công bố. Cả hai bản giữ số đã trao là 1. [Biên bản kiểm thử Cloud](QA.md#kiểm-thử-công-bố-lại-báo-cáo-trên-supabase-cloud) |

## Kết quả theo kịch bản

| Ca | Nơi thực thi | Kết quả đã quan sát |
| --- | --- | --- |
| **06-01 đến 06-04 · Đăng nhập, xác minh và khôi phục** | Android, Auth API, Mailpit | Bốn vai trò đăng nhập và tải dữ liệu phù hợp. Sai mật khẩu và mã OTP sai bị chặn. OTP hợp lệ xác minh tài khoản người chăm sóc hoặc đặt lại mật khẩu. Mật khẩu cũ bị từ chối sau khi đổi. |
| **06-05 đến 06-08 · Khôi phục, mất mạng và đổi tài khoản** | Android, Auth API | Mở lại app giữ đúng tài khoản. Khi mất mạng, app hiện nút thử lại. Nối mạng và thử lại khôi phục đúng phiên. Đăng xuất rồi mở lại dẫn về đăng nhập. Tài khoản người chăm sóc thứ hai không thấy vé của tài khoản trước. Auth API từ chối refresh token đã bị thu hồi. |
| **01 và CT-01 · Tạo đợt, lịch và phân công** | Android, Data API | Điều phối viên mở form tạo đợt trên Android. Qua API, tạo đợt có lịch, điểm phát, đầu mối và tình nguyện viên. Tài khoản ngoài phạm vi không thấy đợt trong danh sách nghiệp vụ của vai trò đó. Đóng tiếp nhận chặn hồ sơ mới và mở lại trước hạn cho phép gửi. |
| **02, CT-02 và CT-03 · Hồ sơ, đăng ký hộ và thông báo** | Android, Data API | Hồ sơ gửi trên Android lưu đúng một bản ghi chờ xét và chưa có vé. API chặn hồ sơ trùng. Đăng ký hộ không cần số điện thoại trả mã hẹn tra được tại bàn. Thông báo đổi lịch đến đúng người, đánh dấu đọc được và tài khoản khác không thấy thông báo. |
| **03–04 · Phân bổ, hủy, cấp lại và xem vé** | Android, Data API | Với 3 hồ sơ đủ điều kiện cho 2 suất, API cấp 2 vé và xếp 1 hồ sơ chờ. Hủy đúng hạn thu hồi vé cũ và cấp lại được 1 suất. Người chăm sóc mở được vé mẫu từ Supabase trên Android và thấy cả QR lẫn mã ngắn. |
| **05 và CT-04 · Giao bằng mã ngắn và QR** | Android, camera mô phỏng, Data API | Android nhận mã ngắn `BC0013` và quét QR `BC0014`. Chọn **Chưa giao** giữ nguyên số lượt. Xác nhận từng vé tạo đúng một bản ghi với phương thức tương ứng `SHORT_CODE` hoặc `QR_SCAN`. Mã sai đợt, bị hủy hoặc đã dùng bị từ chối. Hai yêu cầu xác nhận cùng vé hoặc hai vé tranh suất thực chuẩn bị cuối đều chỉ tạo một lượt giao. |
| **07 · Cam kết và xác nhận nguồn** | Data API | Cam kết 10 suất và xác nhận 3. Thêm 2 suất tự chuẩn bị đưa tổng xác nhận lên 5. Với 6 hồ sơ đủ điều kiện, hệ thống cấp 5 vé và xếp 1 hồ sơ chờ. Giảm nguồn dưới số đã cấp bị chặn. Gửi lại cùng yêu cầu không tạo thêm cam kết. |
| **08 và CT-05–07 · Đóng đợt, công bố và sửa báo cáo** | Data API, Android | Đóng đợt sau giờ phát, ghi trạng thái không đến nhận và thu hồi vé chưa dùng. Hai yêu cầu đóng chỉ cho một bản chốt. Nhà hảo tâm xem được bản đã công bố. Sau điều chỉnh, bản 1 vẫn hiển thị cho đến khi công bố bản 2. Android hiển thị bản 2 và chỉ hiện ghi chú công khai. |

## Phát hiện và phạm vi nghiệm thu

- Khi công bố từ phiên bản cũ, API giữ nguyên bản đang công bố và trả thông báo yêu cầu tải lại, kèm SQLSTATE `40001` và HTTP `500`. Việc lưu và công bố phiên bản mới đã được kiểm tra tiếp trong cùng lượt thử.
- Bộ SQL 03 và 04 có các giả định về thông báo và vé mẫu ban đầu. Sau khi các ca Android và API tiêu thụ vé hoặc sinh thông báo, hai bộ hết thỏa điều kiện đầu vào. Cả bốn bộ đạt khi chạy lại trên Supabase QA với seed mới.
- Lượt kiểm thử Android ngày 16/12 dùng camera mô phỏng và Supabase QA riêng. Bằng chứng Cloud trong bảng thuộc ca công bố lại báo cáo ngày 15/12. Camera điện thoại thật, nghiệm thu đầy đủ trên Cloud và các ca còn lại trong checklist kiểm thử tay chưa được xác minh trong lượt này.
- Các thay đổi cục bộ làm cơ sở cho lượt QA Android được ghi theo trạng thái workspace. Kết quả đã chạy lại trực tiếp trên `main` tại `36188a1` là 50 ca JVM và giải mã QR độc lập.

## Tài liệu và lệnh đối chiếu

- [Checklist kiểm thử tay](KE_HOACH_KIEM_THU_TAY.md) liệt kê tài khoản, dữ liệu đầu vào, thao tác và kỳ vọng cho từng ca.
- [Bộ kiểm thử SQL](../supabase/tests) gồm nghiệp vụ lõi, tài khoản và cam kết, lịch và thông báo, báo cáo theo phiên bản.
- [Hướng dẫn triển khai QA](HUONG_DAN_TRIEN_KHAI_SUPABASE.md) mô tả Supabase local, dữ liệu seed, Mailpit và build APK.
- [Báo cáo phân công và đóng góp](BAO_CAO_PHAN_CONG.md) đối chiếu tác giả và các commit của từng tính năng.

```bash
BCC_QA_OUTPUT=/tmp/bcc-qa ./tools/qa/check-local.sh
BCC_QA_OUTPUT=/tmp/bcc-qa-render ./tools/qa/check-local.sh --render
./gradlew :app:assembleDebug :app:lintDebug
```
