# Kiến trúc MVC trên Android

Tài liệu mô tả ranh giới trách nhiệm giữa các tầng **Model**, **View** và **Controller** trong module `:app` sau khi tách từ `MainActivity.kt` và `DemoStore.kt`.

## 1. Tầng View (`res/layout/` và Custom Views)
- Các file XML trong `app/src/main/res/layout/` định nghĩa bố cục màn hình theo vai trò (`screen_home.xml`, `screen_detail.xml`, `screen_form.xml`, `screen_manage.xml`, `screen_distribution.xml`, `screen_donor_home.xml`, `screen_profile.xml`, ...).
- Các Custom View vẽ bằng Canvas (`MealArtView`, `UiIcon`, `QrView`) và `R.id` được giữ nguyên vị trí lớp để XML và bộ dựng ảnh QA (`tools/qa/RenderPreview.kt`) hoạt động ổn định.
- `UiUtils.kt` cung cấp các hàm tiện ích dùng chung (`text`, `visible`, `click`, `toast`, `info`) giúp Controller gắn dữ liệu vào View ngắn gọn.

## 2. Tầng Controller (`ui/`)
Mỗi vai trò có Controller riêng nhận `Activity`, `ScreenData`, `MealActions` và `LinearLayout` nội dung:
- `CaregiverController`: trang chủ đợt, chi tiết đợt, đăng ký suất ăn, danh sách đăng ký, vé QR/mã ngắn, hủy suất và kết quả hỗ trợ.
- `CoordinatorController`: tổng quan, tạo đợt mới, quản lý danh sách hồ sơ, lọc trạng thái, duyệt điều kiện, phân bổ, cấp lại từ hàng chờ, đăng ký hộ và cập nhật chỉ tiêu nguồn.
- `VolunteerController`: chọn đợt được phân công, kiểm tra mã ngắn, xác nhận giao suất 1 lần, xem danh sách đã trao và hướng dẫn xử lý ngoại lệ.
- `DonorController`: xem đợt, gửi cam kết đồng hành theo đợt/tuần/tháng, theo dõi cam kết và báo cáo minh bạch.
- `AccountController`: hiển thị thông tin tài khoản/vai trò hiện tại, làm mới dữ liệu hoặc đăng xuất (khi kết nối Supabase), đổi vai trò và khôi phục dữ liệu mẫu (khi chạy Demo).
- `MainActivity.kt`: giữ vai trò shell điều phối màn hình, xử lý thanh điều hướng theo vai trò, nút Quay lại và lưu trạng thái bản nháp khi xoay màn hình.

## 3. Tầng Model & Data (`domain/`, `data/`)
- `domain/model/DomainModels.kt`: định nghĩa `RegistrationStatus`, `UserRole`, `Campaign`, `Registration`, `Commitment`, `UserProfile`.
- `domain/repository/Repositories.kt`: định nghĩa các interface `CampaignRepository`, `RegistrationRepository`, `DonorRepository`, `AuthRepository`.
- `data/demo/DemoRepositories.kt`: cài đặt repository trên `DemoStore` (`SharedPreferences`).
- `data/remote/SupabaseRepositories.kt`: kết nối Supabase Auth, PostgREST và RPC; `RepositoryProvider` giữ kết nối trong bộ nhớ tiến trình.
- `ui/shell/MealActions.kt`: cầu nối chạy tác vụ bất đồng bộ trên `SingleThreadExecutor`, hiển thị dialog tải, thực thi RPC và đồng bộ lại `ScreenData`.
