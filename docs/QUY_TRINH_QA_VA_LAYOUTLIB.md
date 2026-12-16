# Quy trình kiểm thử cục bộ Android, Layoutlib và SQL

Tổng hợp các lớp kiểm thử được sử dụng để xác minh giao diện XML, logic nghiệp vụ Android và cơ sở dữ liệu Supabase local.

## 1. Kiểm thử Build & Lint Android
```bash
./gradlew :app:assembleDebug :app:lintDebug
```
- Xác minh biên dịch Kotlin/XML với AGP `9.4.1`, `compileSdk = 36` và xuất APK tại `app/build/outputs/apk/debug/app-debug.apk`.
- Kiểm tra Lint không có lỗi chặn (`0 errors`).

## 2. Kiểm thử giao diện XML & QR cục bộ (`tools/qa/`)
- **Layoutlib (`RenderPreview.kt`):** dựng tự động các cấu hình màn hình (dọc, ngang, màn nhỏ, chữ lớn) bằng reflection gọi `render()` của `MainActivity`, kiểm tra ảnh đầu/cuối vùng cuộn.
- **Kiểm tra QR (`OpenCV`):** xác minh mã QR do `QrView` vẽ cho vé mẫu `BC0013` có thể giải mã chính xác.
- **Logic mẫu (`DomainChecks`):** chạy các ca kiểm tra nghiệp vụ cục bộ trên JVM.

## 3. Kiểm thử Database & RPC trên Supabase local
```bash
npx --yes supabase@3.3.0 start
psql -X -v ON_ERROR_STOP=1 postgresql://postgres:postgres@127.0.0.1:54322/postgres \
  -f supabase/tests/01_business_rules_test.sql
```
- Chạy trong một giao dịch `BEGIN ... ROLLBACK` với `plpgsql.check_asserts = on`.
- Kiểm tra đủ 3 tài khoản theo vai trò (`coordinator`, `caregiver`, `volunteer`), xác minh thứ tự xếp suất, kịch bản `35/30/5`, phân quyền đọc RLS và giao nhận idempotent.
