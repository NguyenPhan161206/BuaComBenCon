# CT-04 Quét QR bằng camera khi giao suất

## Kết quả bàn giao

Tình nguyện viên quét QR của vé để mở cùng hộp xác minh mà luồng nhập mã ngắn đang dùng. Quét và xác minh là thao tác đọc. Chỉ nút **Đã giao suất** mới ghi lượt giao. Bản MVP đã sinh QR với payload là mã vé, có `verify_ticket` và `confirm_handover`. [Kế hoạch MVP 05](../MVP/05_KE_HOACH_GIAO_SUAT.md)

## Các bước thực hiện

1. **Đặt điểm mở scanner ở màn Phát suất.** Chỉ hiện nút **Quét QR** khi đã chọn đợt được phân công, bản app có scanner và thiết bị có camera. Giữ nút kiểm tra mã nhập tay. Camera được khai báo là phần cứng tùy chọn và chỉ yêu cầu quyền lúc mở máy quét.
2. **Tích hợp máy quét Android.** Dùng `com.journeyapps:zxing-android-embedded:4.3.0`, bật `android.useAndroidX=true` và chạy `ScanContract` trong một `ComponentActivity` nhỏ ở `app/src/main/java`, chỉ bật định dạng QR. Khai báo Activity nội bộ, không xuất cho app khác. Luồng Kotlin dùng chung nhận kết quả từ Activity dạng mã chuỗi. Bản biên dịch SDK thô phục vụ QA không biên dịch lớp Java này, nên kiểm tra lớp scanner có trong bản build trước khi hiện nút. Dùng APK Gradle để nghiệm thu camera và tách đầu ra SDK thô khỏi đường dẫn APK Gradle. [Tài liệu tích hợp ZXing](https://github.com/journeyapps/zxing-android-embedded#usage-with-scancontract)
3. **Xử lý kết quả một lần.** Gắn phiên, người dùng và mã đợt đang chọn với lần mở scanner. Khi kết quả về, bỏ qua nếu phiên hoặc đợt đã đổi. Loại nội dung rỗng, URL và payload khác định dạng mã vé được repo hỗ trợ. Hủy quét, từ chối quyền hoặc mất camera đưa về màn nhập tay và giữ nội dung đang nhập. Không lưu ảnh, log mã vé hay mở URL từ QR.
4. **Dùng lại xác minh và ghi giao.** Truyền mã QR vào `verify_ticket` cùng mã đợt. Nếu hợp lệ, mở hộp **Chưa giao / Đã giao suất**. Khi xác nhận, gọi `confirm_handover` với `p_verification_method=QR_SCAN`. Nhập tay gửi `SHORT_CODE`. Phần xử lý mất phản hồi gửi lại cùng mã, đợt và phương thức để server đối chiếu kết quả.
5. **Chạy hồi quy.** Dùng APK Gradle trên thiết bị có camera và QR hiển thị trên thiết bị thứ hai. Chạy lại ca nhập mã ngắn và bộ kiểm tra SDK thô. Đối chiếu `handovers.verification_method` trong Supabase Studio cùng trạng thái ở ĐP1 và G1.

## Kiểm thử và nghiệm thu

| Ca | Tài khoản | Dữ liệu phải thấy |
| --- | --- | --- |
| Quét hợp lệ, chọn Chưa giao | TN1 → ĐP1, G1 | Cùng kết quả xác minh với mã ngắn. Số đã giao giữ nguyên, vé còn hiệu lực. |
| Quét hợp lệ, xác nhận giao | TN1 → G1, ĐP1 | Một lượt `QR_SCAN`, vé đã dùng, hồ sơ Đã nhận, tổng tăng một. |
| Mã sai, sai đợt, đã dùng hoặc đã thu hồi | TN1 → ĐP1 | Hiện lỗi phù hợp và tổng đã giao giữ nguyên. |
| Hủy, từ chối camera, đổi phiên hoặc đợt lúc quét | TN1 → TN1 | Quay về màn phù hợp, không mở hộp giao cho đợt hoặc tài khoản cũ. Nhập tay vẫn hoạt động. |
| Mất phản hồi hoặc hai người xác nhận cùng vé | Hai phiên TN1 → ĐP1, G1 | Đối chiếu lại cho đúng một lượt. Hồi quy nhập tay ghi `SHORT_CODE`. |

Ca hoàn thành khi có bằng chứng quét QR thật trên APK Gradle, đối chiếu đúng một lượt giao và bộ kiểm tra nhập mã ngắn chạy đạt.
