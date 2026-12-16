# Báo cáo phần đóng góp: Chuyển đổi kiến trúc Android MVC & Tích hợp Supabase (`qnhu-24/11`)

Tài liệu này tổng hợp kiến trúc, công nghệ, thiết kế cơ sở dữ liệu, luồng nghiệp vụ và kết quả kiểm thử của nhánh `qnhu-24/11` (PR #1) đã được hợp nhất vào `main` tại commit `91f0b1b`.

---

## 1. Phạm vi và lịch sử commit

| Nhánh / Mốc | Commit | Nội dung thực hiện |
| :--- | :--- | :--- |
| `nguyen/task-for-qnhu` | `d76ea93` | Đề xuất chuyển đổi Android MVC và tích hợp Supabase (`docs/DE_XUAT_CHUYEN_DOI_MVC_SUPABASE.md`). |
| `qnhu-24/11` (PR #1) | `b5e873b` | **Giai đoạn 1:** Tách kiến trúc MVC cho Android (`domain/`, `data/demo/`, `ui/*Controller`, `MealActions`, `UiUtils`). |
| `qnhu-24/11` | `40c11ef` | **Giai đoạn 2:** Xây dựng Supabase Backend local (schema, RLS, RPC PL/pgSQL, seed data, bộ kiểm thử SQL). |
| `qnhu-24/11` | `a18f483` | **Giai đoạn 3:** Tích hợp tầng Remote vào Android và tài liệu hướng dẫn triển khai Supabase. |
| `qnhu-24/11` | `94e2d12` | Hoàn thiện tích hợp Supabase và bảo vệ ràng buộc phân bổ (chuyển sang REST/RPC qua HTTP chuẩn, khóa dòng `FOR UPDATE`, tách bảng `recipients` và `campaign_volunteers`). |
| `qnhu-24/11` | `19b3c5e` | Bàn giao nghiệm thu Supabase local và Android Studio (`docs/BAN_GIAO_QNHU_24_11.md`). |

> **Đính chính so với mô tả ban đầu của PR #1:**
> Ở commit `a18f483`, bản đề xuất nhắc tới Supabase Kotlin SDK, Ktor Client và Kotlinx Serialization. Sau commit hoàn thiện `94e2d12`, ứng dụng thực tế **gọi trực tiếp REST Auth, PostgREST Data API và RPC bằng `HttpURLConnection` + `org.json`** để tránh xung đột phiên bản với AGP `9.4.1` (Kotlin tích hợp) và giữ dự án nhẹ, dễ kiểm thử cục bộ.

---

## 2. Công nghệ và công cụ sử dụng

- **Android Client:** Kotlin + XML Views, giữ nguyên 1 module `:app`, `compileSdk = 36`, Gradle `9.6.0`, AGP `9.4.1`, đích JVM `11` (nghiệm thu Gradle wrapper bằng JDK `25`).
- **Mạng & bất đồng bộ:** `HttpURLConnection` + `org.json` (`JSONObject` / `JSONArray`), chạy mạng trên `Executors.newSingleThreadExecutor()`, cập nhật UI qua `runOnUiThread`.
- **Backend / BaaS (Supabase local qua Docker & Supabase CLI `3.3.0`):**
  - **PostgreSQL 17:** schema, ràng buộc toàn vẹn (`CHECK`, `UNIQUE`, FK), trigger, RPC viết bằng **PL/pgSQL**, **Row Level Security (RLS)**.
  - **Supabase Auth (GoTrue):** đăng nhập email/mật khẩu, xác nhận email OTP, khôi phục mật khẩu, tự làm mới `access_token` bằng `refresh_token` khi còn dưới 30 giây.
  - **PostgREST Data API:** truy vấn đọc bảng (có phân trang `limit`/`offset`) và gọi RPC (`/rest/v1/rpc/<ten_ham>`).
  - **Mailpit:** nhận email xác nhận và khôi phục mật khẩu ở môi trường thử local (`http://127.0.0.1:54324`).
- **Kiểm thử & QA:** `psql` với `supabase/tests/01_business_rules_test.sql`, Gradle `:app:assembleDebug :app:lintDebug`, JVM `DomainChecks`, layoutlib (`RenderPreview.kt`), OpenCV kiểm tra mã QR.

---

## 3. Kiến trúc Android MVC

Mã nguồn được tách từ `MainActivity.kt` và `DemoStore.kt` cũ thành các lớp rõ ràng theo trách nhiệm:

```text
app/src/main/kotlin/vn/edu/buacombencon/
├── MainActivity.kt                  # Vòng đời, điều hướng và khung chung (giữ render() cho QA layoutlib)
├── DemoStore.kt                     # Kho dữ liệu mẫu cục bộ (SharedPreferences)
├── domain/
│   ├── model/DomainModels.kt        # RegistrationStatus, UserRole, Campaign, Registration, Commitment, UserProfile
│   └── repository/Repositories.kt   # Interface: Campaign, Registration, Donor, Auth Repository
├── data/
│   ├── RepositoryProvider.kt        # Giữ SupabaseRepository trong bộ nhớ tiến trình
│   ├── demo/DemoRepositories.kt     # Cài đặt repository trên dữ liệu mẫu cục bộ
│   └── remote/
│       ├── SupabaseConfig.kt        # URL mặc định khi chạy local (http://10.0.2.2:54321)
│       └── SupabaseRepositories.kt  # Auth, refresh token, snapshot(), rows(), rpc(), ApiError
└── ui/
    ├── shell/
    │   ├── MealActions.kt           # Cầu nối Controller -> Repository/RPC, dialog loading, xử lý lỗi
    │   └── UiUtils.kt               # Tiện ích gắn dữ liệu View, click, toast/dialog
    ├── caregiver/CaregiverController.kt
    ├── coordinator/CoordinatorController.kt
    ├── volunteer/VolunteerController.kt
    ├── donor/DonorController.kt
    └── account/AccountController.kt
```

- **View:** giữ nguyên layout XML trong `res/layout/`, `R.id` và các custom View (`MealArtView`, `UiIcon`, `QrView`) để đảm bảo tương thích với bộ dựng ảnh QA `RenderPreview.kt`.
- **Controller:** mỗi vai trò có một Controller riêng; mọi thao tác đọc/ghi đi qua `MealActions` để tách biệt giao diện với nguồn dữ liệu.
- **Model & Data:** tách riêng `domain/` (mô hình & hợp đồng), `data/demo/` (offline) và `data/remote/` (Supabase HTTP).
- **An toàn kết nối:** `SupabaseRepository` chỉ chấp nhận `https`, hoặc `http` tới host local (`10.0.2.2`, `127.0.0.1`, `localhost`), tắt redirect tự động (`instanceFollowRedirects = false`) và chỉ dùng publishable key kèm Bearer token của phiên đăng nhập.

---

## 4. Thiết kế cơ sở dữ liệu & bảo mật RLS

### 4.1. Chín bảng dữ liệu (`supabase/migrations/20261124000001_initial_schema.sql`)

| Bảng | Mô tả & ràng buộc chính |
| :--- | :--- |
| `profiles` | Gắn 1-1 với `auth.users(id)`. Trigger `create_caregiver_profile` tự tạo hồ sơ vai trò `caregiver` khi đăng ký tài khoản mới. |
| `campaigns` | Lưu thông tin đợt, chỉ tiêu (`pledged_supply`, `confirmed_supply`, `prepared_supply` với `prepared_supply <= confirmed_supply`) và 7 mốc thời gian có ràng buộc thứ tự (`campaign_schedule_order`). |
| `campaign_volunteers` | Bảng N-N phân công tình nguyện viên theo từng đợt (`campaign_id`, `volunteer_id`). |
| `recipients` | Tách danh tính người nhận khỏi tài khoản đăng nhập với `UNIQUE (name_key, phone)`, hỗ trợ đăng ký hộ và trường hợp dùng chung SĐT nhưng khác tên. |
| `registrations` | Hồ sơ đăng ký (`PENDING`, `REJECTED`, `ALLOCATED`, `WAITING`, `RECEIVED`, `CANCELLED`), `UNIQUE (campaign_id, recipient_id)`, `queue_number` tự tăng, lưu tách `completed_info_at` và `reviewed_at`. |
| `tickets` | Vé nhận suất (`ticket_code`, `qr_payload`, `is_used`, `is_revoked`, `valid_from`, `valid_until`), quan hệ 1-1 với `registrations`. |
| `handovers` | Lượt giao thực tế, `UNIQUE (registration_id)` để chống giao trùng; phương thức `QR_SCAN`, `SHORT_CODE`, `MANUAL_DISPATCH`. |
| `commitments` | Cam kết đồng hành của nhà hảo tâm, tách biệt khỏi `confirmed_supply`. |
| `audit_logs` | Nhật ký thao tác nghiệp vụ (`SUBMIT`, `REVIEW`, `ALLOCATE`, `CANCEL`, `REALLOCATE`, `HANDOVER`). |

### 4.2. Chính sách phân quyền RLS (`supabase/migrations/20261124000002_rls_policies.sql`)

- Bật RLS trên toàn bộ **9 bảng**.
- Thu hồi quyền mặc định từ `PUBLIC, anon, authenticated`; chỉ cấp quyền **`SELECT`** trên 5 bảng (`profiles`, `campaigns`, `registrations`, `tickets`, `commitments`) cho `authenticated`.
- Mọi thao tác **ghi** bắt buộc đi qua hàm RPC `SECURITY DEFINER` (`SET search_path = ''`).
- 3 hàm kiểm tra quyền: `current_user_role()`, `can_manage_campaign(campaign_id)`, `can_distribute(campaign_id)`.
- Phạm vi đọc theo vai trò:
  - **Người chăm sóc (`caregiver`):** chỉ đọc hồ sơ và vé của mình (`user_id = auth.uid()`).
  - **Điều phối viên (`coordinator`):** đọc đợt mình sở hữu cùng hồ sơ, vé và cam kết thuộc đợt đó.
  - **Tình nguyện viên (`volunteer`):** chỉ đọc đợt được phân công trong `campaign_volunteers`, **không đọc trực tiếp bảng `registrations`**.
  - **Nhà hảo tâm (`donor`):** đọc cam kết của mình và xem báo cáo tổng hợp đợt đã công bố qua `campaign_summary()`.

---

## 5. Luồng nghiệp vụ & hàm RPC (`supabase/migrations/20261124000003_business_logic_rpcs.sql`)

```mermaid
flowchart LR
    A["Tự đăng ký / Đăng ký hộ<br/>submit_registration()"] --> B["PENDING<br/>(is_approved = NULL)"]
    B -- "Thiếu thông tin" --> B2["Bổ sung đúng hạn<br/>complete_registration()"]
    B2 --> B
    B -- "Xét đạt<br/>review_registration()" --> C{"Đã phân bổ lần đầu?"}
    B -- "Không đạt" --> R["REJECTED"]
    C -- "Chưa" --> D["Phân bổ lần đầu<br/>allocate_campaign_meals()"]
    C -- "Đã phân bổ (xét muộn)" --> W["WAITING"]
    D -- "Trong confirmed_supply" --> E["ALLOCATED + cấp ticket"]
    D -- "Vượt confirmed_supply" --> W
    E -- "Hủy đúng hạn<br/>cancel_registration()" --> X["CANCELLED + thu hồi vé"]
    X -. "Cấp lại suất trống<br/>reallocate_meal()" .-> W
    W -- "Hồ sơ đầu hàng chờ" --> E
    E -- "Xác nhận giao<br/>confirm_handover()" --> F["RECEIVED + ghi handovers"]
```

### Danh sách 13 RPC cấp quyền cho `authenticated`
- Hồ sơ & xếp suất: `submit_registration`, `complete_registration`, `review_registration`, `allocate_campaign_meals`, `cancel_registration`, `reallocate_meal`.
- Phát suất: `verify_ticket`, `confirm_handover`.
- Đợt & nguồn suất: `create_campaign`, `update_campaign_supply`, `set_registration_open`, `campaign_summary`.
- Nhà hảo tâm: `save_commitment`.
- Hai hàm nội bộ `lock_campaign` và `issue_ticket` bị thu hồi quyền `EXECUTE` khỏi `PUBLIC, anon, authenticated`.

### Quy tắc kỹ thuật cốt lõi
1. **Thứ tự xếp suất công bằng:** `ORDER BY completed_info_at ASC, queue_number ASC` (ưu tiên mốc hồ sơ đủ thông tin trước; nếu trùng mốc thì ưu tiên số tiếp nhận nhỏ hơn). Thời điểm xét `reviewed_at` lưu riêng để hồ sơ xét muộn vẫn vào đúng thứ tự hàng chờ mà không ảnh hưởng suất đã cấp.
2. **Khóa bi quan chống tranh chấp đồng thời:** mọi RPC làm thay đổi số suất đều gọi `lock_campaign()` (`SELECT ... FROM public.campaigns WHERE id = p_campaign_id FOR UPDATE`) làm khóa đầu tiên để tránh race condition và deadlock.
3. **Giao nhận an toàn khi gửi lại (idempotent):** `verify_ticket()` chỉ kiểm tra và không tăng số đã trao; `confirm_handover()` kiểm tra bảng `handovers` trước — nếu mã đã được ghi nhận thì trả `already_recorded: true` cùng `handover_time` cũ.
4. **Dùng đồng hồ server:** kiểm tra mọi mốc thời gian bằng `clock_timestamp()` của PostgreSQL.
5. **Tách riêng 4 chỉ số nguồn suất:** `pledged` (cam kết), `confirmed` (xác nhận), `prepared` (thực chuẩn bị) và `received` (đã trao).

---

## 6. Kết quả kiểm thử (theo `docs/QA.md`)

| Hạng mục | Kết quả ghi nhận |
| :--- | :--- |
| Gradle `:app:assembleDebug :app:lintDebug` | Build debug thành công; Lint 0 lỗi, 339 cảnh báo. |
| Demo & XML | 18/18 ca nghiệp vụ demo đạt; OpenCV đọc đúng QR `BC0013`; layoutlib dựng 32/32 cấu hình. |
| SQL (`supabase/tests/01_business_rules_test.sql`) | Đạt các ca bổ sung muộn, trùng mốc thời gian, xét muộn, hủy & thu hồi vé, cấp lại, 35 hồ sơ / 30 suất (`30 ALLOCATED`, `5 WAITING`), phạm vi đọc tình nguyện viên và `confirm_handover()` idempotent. |
| Auth & Mailpit | 4 tài khoản mẫu đăng nhập đúng vai trò; luồng xác nhận email và khôi phục mật khẩu hoạt động qua Mailpit. |
| Giao dịch đồng thời | Hai yêu cầu cùng mã chỉ ghi 1 lượt giao; hai mã tranh suất cuối, hai yêu cầu cấp lại tranh suất cuối và hủy khi đang phát đều giữ đúng số suất. |
| Android Emulator | Tại mốc bàn giao `19b3c5e`, AVD API 36 chưa hoàn tất khởi động phần mềm nên bước chạy APK trực tiếp trên emulator được ghi chú để nghiệm thu sau. |

---

## 7. Phân biệt với phần `main` mở rộng sau merge

Sau khi `qnhu-24/11` được merge vào `main` (`91f0b1b`), nhóm đã phát triển tiếp trên nền tảng này:
- Chuyển cấu hình kết nối sang Supabase Cloud và bỏ chế độ demo (`46bbe97`).
- Thêm lưu phiên mã hóa (`SessionStorage.kt`), màn hình đăng nhập/đăng ký (`screen_auth.xml`), chỉnh sửa hồ sơ và duyệt cam kết (`CommitmentReviewSection.kt`).
- Bổ sung các migration mới cho lịch trình đợt (`CampaignScheduleForm.kt`), đăng ký hộ bàn hỗ trợ không cần SĐT, thông báo (`NotificationInbox.kt`), quét QR camera (`TicketScannerActivity.java` dùng ZXing), đóng đợt và báo cáo có phiên bản (`CampaignReportController.kt`).
