# Bữa cơm bên con

Ứng dụng Android hỗ trợ tổ chức các đợt trao suất ăn cho gia đình có trẻ nằm viện. App dùng **Kotlin và XML** ở phía Android, **Supabase Auth** để đăng nhập và **PostgreSQL trên Supabase Cloud** để lưu dữ liệu. Android gọi Data API và các hàm SQL qua RPC. Quyền đọc và thao tác phụ thuộc vào tài khoản, vai trò và đợt được phân công.

[Đặc tả MVP](docs/DAC_TA_YEU_CAU_BUA_COM_BEN_CON.md) · [Kế hoạch và phân công](docs/KE_HOACH_PHAN_CONG_DU_AN.md) · [Danh sách CT-01 đến CT-07](docs/DEV/README.md)

## Mở và chạy trong Android Studio

1. Chọn **File → Open** và mở thư mục có `settings.gradle.kts`.
2. Trong **Settings → Build, Execution, Deployment → Build Tools → Gradle**, chọn Gradle JDK đi kèm Android Studio.
3. Chờ **Gradle Sync**. Dự án dùng AGP `9.4.1`, Gradle `9.6.0`, Android SDK Platform `36` và đích JVM `11`.
4. Chọn cấu hình **Bữa cơm bên con** hoặc module `app`, chọn điện thoại hoặc máy ảo API 26 trở lên, rồi bấm **Run ▶**. Bạn có thể thao tác với thiết bị trong **Running Devices**.
5. Đăng nhập bằng tài khoản Supabase do nhóm cấp. Khi app tải được dữ liệu, thanh đầu màn hình hiện **Đã kết nối Supabase**. Để thử vai trò khác, đăng xuất rồi dùng tài khoản tương ứng.

Nếu chuyển sang máy khác, để Android Studio tạo lại `local.properties` hoặc cập nhật đường dẫn SDK của máy đó. Project URL và publishable key nằm trong [SupabaseConfig.kt](app/src/main/kotlin/vn/edu/buacombencon/data/remote/SupabaseConfig.kt). Mật khẩu, secret key và khóa `service_role` được quản lý riêng. [Hướng dẫn triển khai Supabase](docs/HUONG_DAN_TRIEN_KHAI_SUPABASE.md)

## Các vai trò

| Vai trò | Chức năng |
| --- | --- |
| Người chăm sóc | Tìm đợt, đăng ký hoặc hủy, theo dõi hồ sơ và thông báo trong app, mở vé QR/mã ngắn, xem báo cáo đã công bố |
| Điều phối viên | Tạo đợt, chỉnh lịch và điểm phát, phân công tình nguyện viên, đăng ký hộ, tra hồ sơ tại bàn, xét và phân bổ, xét cam kết, cập nhật nguồn suất, chốt, điều chỉnh và công bố báo cáo |
| Tình nguyện viên | Chọn đợt được giao, quét QR hoặc nhập mã ngắn, xác nhận đã giao và xem các lượt đã trao |
| Nhà hảo tâm | Chọn đợt, gửi cam kết, theo dõi kết quả xét và xem báo cáo đã công bố |

Màn **Tài khoản** hỗ trợ xem thông tin, cập nhật liên hệ và đăng xuất. Thao tác kiểm thử ghi dữ liệu lên Supabase Cloud. Dùng tài khoản QA, đợt có nhãn QA và thông tin giả khi trình diễn.

## Thử luồng hoàn chỉnh

1. **Điều phối viên** tạo đợt QA có hạn đăng ký, giờ phân bổ và giờ phát phù hợp. Chọn tình nguyện viên lúc tạo hoặc vào **Đợt hỗ trợ → Quản lý đợt → Phân công tình nguyện viên**, chọn người và xác nhận.
2. **Gia đình** vào **Trang chủ → Tìm suất ăn**, mở đợt QA và gửi đăng ký. Hồ sơ xuất hiện trong **Đăng ký** với trạng thái **Đã tiếp nhận**.
3. **Điều phối viên** xét hồ sơ và bấm **Phân bổ lần đầu** khi đến mốc phân bổ. Cập nhật số suất thực chuẩn bị trước khi phát.
4. **Gia đình** mở **Xem mã nhận suất**. **Tình nguyện viên** chọn cùng đợt trong **Phát suất**, quét QR hoặc nhập mã ngắn trong giờ phát, rồi bấm **Đã giao suất**. Kiểm tra lại vé để xác minh mã chỉ dùng một lần.
5. Sau giờ phát, **Điều phối viên** chốt và công bố báo cáo. **Gia đình** và **Nhà hảo tâm** xem bản đã công bố trong **Kết quả**. Khi điều chỉnh báo cáo sau chốt, công bố phiên bản mới để cập nhật màn Kết quả.

Để thử cam kết, **Nhà hảo tâm** chọn đợt và gửi số suất mong muốn hỗ trợ. **Điều phối viên** mở cùng đợt để xác nhận toàn bộ, một phần hoặc từ chối. Nhà hảo tâm kiểm tra kết quả trong **Cam kết**. Báo cáo theo dõi riêng số cam kết, số xác nhận, số thực chuẩn bị, số đã trao và số chưa trao.

## Cấu trúc mã nguồn

| Phần | Vị trí |
| --- | --- |
| Khung ứng dụng, điều hướng và phiên | `app/src/main/kotlin/vn/edu/buacombencon/MainActivity.kt` |
| Hành vi theo vai trò | Các controller trong `app/src/main/kotlin/vn/edu/buacombencon/ui/` |
| Màn hình | XML trong `app/src/main/res/layout/`, mở bằng **Code / Split / Design** trong Android Studio |
| Gọi Supabase Auth, Data API và RPC | [SupabaseRepositories.kt](app/src/main/kotlin/vn/edu/buacombencon/data/remote/SupabaseRepositories.kt) |
| Schema, phân quyền và nghiệp vụ phía máy chủ | [Migrations](supabase/migrations) và [kiểm thử SQL](supabase/tests) |

## Build và kiểm thử

Trong Android Studio, dùng **Run ▶** để build và cài hoặc **Build → Build APK(s)** để tạo APK. Có thể chạy Gradle trên Windows bằng PowerShell.

```powershell
.\gradlew.bat :app:assembleDebug :app:lintDebug
```

Trên macOS/Linux, dùng `./gradlew :app:assembleDebug :app:lintDebug`. APK hiện tại được tạo tại `app/build/outputs/apk/debug/app-debug.apk`. Bản APK trong thư mục `apk/` và [ảnh tổng quan](docs/ui-overview.png) thuộc các bản thử cũ.

Phạm vi hiện tại là Android và thông báo trong app. Xác nhận giao suất cần kết nối Supabase để kiểm tra vé và lưu lượt giao. Xem kết quả theo phiên bản và môi trường trong [QA.md](docs/QA.md) và dùng [checklist kiểm thử tay](docs/KE_HOACH_KIEM_THU_TAY.md) khi chạy lại.
