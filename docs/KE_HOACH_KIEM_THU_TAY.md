# Checklist kiểm thử tay Bữa cơm bên con

Checklist dùng bản Android build từ `main` tại `91f0b1b` và kết nối Supabase local đã áp dụng migration đến `20261130000004_profile_and_commitment_review.sql`. Một người thực hiện toàn bộ lượt thử bằng cách luân phiên các tài khoản. Mỗi dòng là một ca cần kiểm tra.

## Tài khoản và dữ liệu bàn giao cho người thử

| Tài khoản | Vai trò và phạm vi dữ liệu thử |
| --- | --- |
| G1 | Người chăm sóc, `giadinh@buacombencon.vn`. Chủ hồ sơ chính A1. |
| ĐP1 | Điều phối viên, `dieuphoi@buacombencon.vn`. Phụ trách các đợt A, B, C. |
| TN1 | Tình nguyện viên, `tinhnguyen@buacombencon.vn`. Được phân công cho các đợt A, B, C. |
| NH1 | Nhà hảo tâm, `nhahaotam@buacombencon.vn`. Chủ cam kết chính C1. |
| G2 | Người chăm sóc thứ hai, có thể dùng tài khoản mới của ca 06-03. Chủ hồ sơ A2. |
| ĐP2, TN2, NH2 | Tài khoản thử bổ sung do nhóm chuẩn bị. ĐP2 không phụ trách A, B, C, TN2 không được phân công A, B, C, NH2 có dữ liệu cam kết của riêng mình. |

Địa chỉ đăng nhập và cấu hình của bốn tài khoản mẫu lấy từ [hướng dẫn Supabase local](HUONG_DAN_TRIEN_KHAI_SUPABASE.md) và [dữ liệu seed](../supabase/seed.sql). Mọi tên, số liên hệ và ghi chú dùng trong lượt thử đều là dữ liệu giả.

| Dữ liệu thử | Trạng thái xuất phát |
| --- | --- |
| **A · Luồng chính** | Đợt mới của ĐP1, TN1 phụ trách. Mốc cuối mục 01 có 2 suất tự chuẩn bị, 2 suất xác nhận, 2 suất thực chuẩn bị, 0 cam kết, 0 lượt giao. G1 gửi A1 trước, G2 gửi A2 sau. ĐP1 tạo hồ sơ hộ A3 còn thiếu thông tin và bổ sung sau A2. Dùng A4 cho ca từ chối và A5 cho ca chưa xét. Mỗi hồ sơ có danh tính thử riêng. Giữ vé A1 để kiểm tra giao suất. A1–A5 là tên quy ước, ghi lại mã thực tế từ danh sách của ĐP1. |
| **B · Ca biên** | Dùng các đợt hoặc bộ hồ sơ độc lập cho từng ca làm thay đổi dữ liệu. Chuẩn bị hồ sơ trùng mốc đủ thông tin, 35 hồ sơ đủ điều kiện cho 30 suất, đợt có đúng một chỗ cấp lại, đợt có 2 vé hợp lệ nhưng chỉ còn 1 suất thực chuẩn bị, vé trước giờ và hết giờ. Với ca đổi ngày/bộ lọc, có đợt hôm nay, ngày mai và bữa chiều. |
| **C · Cam kết và nguồn** | Đợt mới của ĐP1, TN1 phụ trách, chưa có cam kết hoặc lượt giao. Nguồn tự chuẩn bị, tổng xác nhận và thực chuẩn bị đều là 0. Nếu tạo đợt qua app, tạo với 1 suất rồi đưa nguồn tự chuẩn bị về 0 trước lượt thử. C1 là cam kết 10 suất của NH1, C2 là cam kết 4 suất của NH2, C3 là cam kết 6 suất của NH1. Chuẩn bị 6 hồ sơ đủ điều kiện cho lượt phân bổ tại 07-08. |
| **`c0` và `c1` · Dữ liệu mẫu** | `c0` là đợt lưu trữ với số báo cáo **40 / 30 / 30 / 28 / 2** theo thứ tự cam kết, xác nhận, thực chuẩn bị, đã trao, chưa trao. `c1` có 12 lượt giao ban đầu và mã `BC0013` chưa dùng trên dữ liệu vừa nạp. |

Chạy theo thứ tự **06 → 01 → 02 → 03 → 04 → 05 → 07 → 08**. Các ca A giữ cùng mã đợt và cùng hồ sơ qua mọi tài khoản. Ca 04-01 đọc lại trạng thái ngay sau từng lần xét hoặc phân bổ. Báo cáo 08 dùng chính lượt giao của A1. Ca biên B dùng dữ liệu riêng để giữ chuỗi chính liền mạch.

Chuẩn bị giờ tiếp nhận, bổ sung, phân bổ, hạn hủy, chốt cấp lại và khung phát theo **đồng hồ server**. Đợt `c2` của seed chỉ nhận hồ sơ trong 5 phút đầu, vì vậy phù hợp cho lượt thử nhanh. Ca hai phiên cần hai thiết bị hoặc hai emulator, một người có thể mở sẵn hai phiên và thao tác lần lượt sát nhau. Với ca thiếu tài khoản, fixture, mốc giờ hoặc thiết bị, ghi **Bị chặn** kèm lý do. [Hướng dẫn chuẩn bị mốc thử](MVP/01_KE_HOACH_DOT_HO_TRO.md)

Ở tài khoản đối chiếu, đọc dữ liệu sau khi **Làm mới dữ liệu** hoặc đăng nhập lại. Mốc server chi tiết, số tiếp nhận và số bản ghi dùng Supabase Studio ở chế độ đọc khi cần đối chiếu thêm. Mỗi ca ghi **Đạt / Không đạt / Bị chặn**, mã đợt, mã hồ sơ hoặc cam kết nếu có, và số hoặc trạng thái thực tế nếu lệch. Ghi commit, thiết bị và môi trường một lần cho cả lượt.

## 06. Tài khoản và phiên

| Ca và yêu cầu | Tài khoản thao tác | Tài khoản đối chiếu và nơi xem | Dữ liệu mong đợi |
| --- | --- | --- | --- |
| **06-01 · Đăng nhập đủ bốn vai trò** | G1, ĐP1, TN1, NH1 | Từng tài khoản · thanh tab và Tài khoản | G1 mở Trang chủ/Đăng ký, ĐP1 mở Tổng quan/Đợt hỗ trợ/Báo cáo, TN1 mở Phát suất/Đã trao, NH1 mở Đồng hành/Cam kết/Kết quả. Tên và vai trò khớp tài khoản đã đăng nhập. |
| **06-02 · Sai mật khẩu hoặc email chưa xác nhận** | G1 với mật khẩu sai, G mới chưa xác nhận | Cùng phiên · màn đăng nhập | Có phản hồi lỗi phù hợp. App ở màn xác thực và chưa hiển thị dữ liệu nghiệp vụ của tài khoản. |
| **06-03 · Tạo và xác nhận tài khoản** | G mới | G mới · Mailpit, Tài khoản và Đăng ký | Email xác nhận đúng địa chỉ. Mã sai hoặc hết hạn bị từ chối. Mã đúng cho phép đăng nhập với vai trò Người chăm sóc, danh sách hồ sơ ban đầu trống. |
| **06-04 · Khôi phục mật khẩu** | G2 | G2 · Mailpit và đăng nhập | Mã khôi phục sai bị từ chối. Sau khi đặt lại hợp lệ, mật khẩu cũ bị từ chối và mật khẩu mới mở đúng tài khoản G2 cùng dữ liệu trước đó. |
| **06-05 · Khôi phục phiên sau khi đóng app** | G1, ĐP1, TN1, NH1 lần lượt | Cùng tài khoản · màn ban đầu sau khi mở lại | Phiên còn hiệu lực mở lại đúng vai trò và đúng dữ liệu. Xoay màn hình giữ tài khoản hiện tại. Dùng dữ liệu riêng của từng vai trò để phát hiện nhầm phiên. |
| **06-06 · Mất mạng khi khôi phục phiên** | G1 có phiên hợp lệ | G1 · màn khôi phục rồi Đăng ký | App báo lỗi tải/khôi phục và cho thử lại. Khi kết nối trở lại, đọc được hồ sơ của G1. |
| **06-07 · Phiên đã bị thu hồi** | G1 với phiên thử đã bị thu hồi ở server | G1 · màn khi mở lại app | App yêu cầu đăng nhập lại. Sau xác thực lại, dữ liệu của G1 khớp trước khi thu hồi. |
| **06-08 · Đăng xuất và đổi tài khoản** | G1 đăng xuất, G2 đăng nhập. Thử cả menu và tab Tài khoản. | G2 · Đăng ký, form và nút Quay lại | Quay lại dẫn trong phạm vi phiên mới. Hồ sơ, mã và bản nháp của G1 vắng mặt. Đóng mở app sau khi đã đăng xuất vẫn yêu cầu xác thực. |
| **06-09 · Đăng xuất khi mất mạng và phiên trên thiết bị khác** | G1 trên thiết bị 1 | G1 trên thiết bị 1 và phiên G1 riêng trên thiết bị 2 | Thiết bị 1 thoát cục bộ và báo server chưa xác nhận thu hồi. Thiết bị 2 giữ phiên riêng. Thử thêm lượt đăng xuất có mạng để xác nhận phiên vừa thoát trên thiết bị 1 không phục hồi khi mở lại. |
| **06-10 · Sửa tên và số liên hệ** | G1, sau đó NH1 | Cùng tài khoản · Tài khoản sau khi mở lại app. ĐP1 · bản ghi phát sinh sau cập nhật. | Tên và số mới lưu đúng, email và vai trò giữ nguyên. Form cam kết của NH1 đọc liên hệ mới. Hồ sơ hoặc cam kết đã gửi trước đó giữ liên hệ lúc gửi. Hồ sơ mới của G1 dùng giá trị đã nhập trên form. |
| **06-11 · Kiểm tra liên hệ không hợp lệ** | G1 và NH1 | Cùng tài khoản · Tài khoản và form cam kết của NH1 | Tên trống hoặc số sai bị từ chối, dữ liệu hợp lệ trước đó giữ nguyên. G1 có thể lưu số trống trong hồ sơ tài khoản. NH1 phải có số hợp lệ để gửi cam kết. |

## 01. Chuẩn bị và quản lý đợt hỗ trợ

| Ca và yêu cầu | Tài khoản thao tác | Tài khoản đối chiếu và nơi xem | Dữ liệu mong đợi |
| --- | --- | --- | --- |
| **01-01 · Tạo đợt hợp lệ** | ĐP1 | ĐP1 · Đợt hỗ trợ. G1 · Trang chủ/Chi tiết. NH1 · Đồng hành. TN1 · Phát suất. | Chỉ có một đợt mới, cùng tên, ngày và loại bữa trên các màn có hiển thị. G1 thấy khung phát, điểm phát, hạn nhận, tiêu chí và số xác nhận đúng. ĐP1 quản lý được đợt, TN1 mẫu thấy đợt được phân công. Số thực chuẩn bị và đã trao ban đầu bằng 0. |
| **01-02 · Tạo đợt với đầu vào sai** | ĐP1 | ĐP1 · Đợt hỗ trợ. G1 · Trang chủ. | Tên hoặc tiêu chí thiếu, nguồn 0 hoặc 1.001, giờ kết thúc trước giờ bắt đầu hoặc giờ phát không đủ xa đều bị chặn. Danh sách hai bên giữ nguyên số đợt. |
| **01-03 · Tìm đợt theo bộ lọc** | G1 | G1 · Trang chủ. ĐP1 · thông tin ngày và loại bữa. | Hôm nay, Ngày mai và Bữa chiều lọc đúng dữ liệu chuẩn bị ở B. Đợt lưu trữ `c0` không xuất hiện trong danh sách đăng ký mới. |
| **01-04 · Đóng và mở lại kênh nhận trước hạn** | ĐP1 · đợt A | G1, G2 · Chi tiết đợt | Sau đóng, tài khoản chưa có hồ sơ thấy đợt đã đóng và không gửi được. Sau mở lại trước hạn, nút đăng ký xuất hiện trở lại. Mã đợt và dữ liệu đã nhận vẫn giữ nguyên. |
| **01-05 · Mở lại khi đã quá hạn** | ĐP1 · đợt B đã hết hạn nhận | G2 · Chi tiết đợt. ĐP1 · Quản lý đợt. | Server từ chối. G2 vẫn thấy đợt đóng và không có hồ sơ mới. |
| **01-06 · Lưu nguồn và phân biệt các chỉ số** | ĐP1 · đợt A | ĐP1 · Quản lý đợt/Báo cáo. G1 · Chi tiết. TN1 · Phát suất. NH1 · Đồng hành. | ĐP1 thấy tự chuẩn bị 2, xác nhận 2, thực chuẩn bị 2, cam kết 0. G1 và NH1 thấy xác nhận 2, TN1 thấy thực chuẩn bị 2 và đã trao 0. Nhập thực chuẩn bị 3 khi xác nhận 2 bị từ chối. |
| **01-07 · Phạm vi quản lý và phân công** | ĐP1 · đợt A | ĐP2 · Đợt hỗ trợ. TN1 và TN2 · Phát suất. G1 · Trang chủ. | ĐP2 và TN2 không có đợt A trong danh sách nghiệp vụ. TN1 thấy đúng đợt được giao, G1 vẫn có thể xem nội dung đợt công khai. |

## 02. Tự đăng ký và đăng ký hộ

| Ca và yêu cầu | Tài khoản thao tác | Tài khoản đối chiếu và nơi xem | Dữ liệu mong đợi |
| --- | --- | --- | --- |
| **02-01 · Gửi hai hồ sơ tự đăng ký hợp lệ** | G1 gửi A1, G2 gửi A2 sau | G1, G2 · Đăng ký hiện tại. ĐP1 · Quản lý đợt A. | Mỗi người thấy đúng một hồ sơ của mình, ĐP1 thấy cả A1 và A2. Cả hai ở Đã tiếp nhận (`PENDING`), đủ thông tin, chưa xét và chưa có mã. A1 có mốc đủ thông tin sớm hơn A2. |
| **02-02 · Thiếu tên, sai số liên hệ hoặc chưa đồng ý** | G1 hoặc G2 · đợt B | Cùng tài khoản · form/Đăng ký. ĐP1 · Quản lý đợt B. | Form báo đúng dữ liệu cần sửa, nội dung đã nhập còn trên màn và số hồ sơ không tăng. |
| **02-03 · Gửi lại cùng hồ sơ sau bấm lặp hoặc mất phản hồi** | G1 · đợt B | G1 · Đăng ký. ĐP1 · Quản lý đợt B. | Chỉ có một hồ sơ hiệu lực cho cùng người và cùng đợt. Lượt gửi lại không làm tăng số hồ sơ hay tạo thêm vé. |
| **02-04 · Trùng người giữa tự đăng ký và đăng ký hộ** | ĐP1 đăng ký hộ cùng tên và số của hồ sơ G1, có khác khoảng trắng/định dạng số | ĐP1 · Quản lý đợt. G1 · Đăng ký. | Chỉ giữ hồ sơ của cùng người trong đợt. Số hồ sơ và mốc đủ thông tin ban đầu không tăng hoặc bị ghi đè bởi lần thử trùng. |
| **02-05 · Hai người dùng chung số liên hệ** | ĐP1 đăng ký hộ một tên khác với số hồ sơ G1 đã dùng ở B | ĐP1 · Quản lý đợt B. G1 · Đăng ký. | Hai người có hai hồ sơ khi tên chuẩn hóa khác nhau. Hồ sơ hộ không gắn tự động vào tài khoản G1 chỉ vì chung số. |
| **02-06 · Đăng ký hộ còn thiếu thông tin** | ĐP1 tạo A3 | ĐP1 · Quản lý đợt A. G1 và G2 · Đăng ký. | Có một hồ sơ hộ A3 ở `PENDING`, đã xác nhận đồng ý, còn chờ bổ sung và chưa có mã. A3 chưa gắn với tài khoản nào trong hai tài khoản Người chăm sóc. |
| **02-07 · Bổ sung sau hạn nhận mới nhưng còn hạn bổ sung** | ĐP1 bổ sung A3. G2 thử gửi mới ở đợt B có cùng điều kiện giờ. | ĐP1 · Quản lý đợt A và B. G2 · Đăng ký. | A3 giữ mã hồ sơ, nhận mốc đủ thông tin tại lúc bổ sung, vẫn `PENDING`. B từ chối hồ sơ mới dù còn hạn bổ sung. Sau hạn bổ sung, một hồ sơ B còn thiếu giữ nguyên trạng thái khi thử bổ sung. |
| **02-08 · Gửi từ form mở trước khi đợt đóng** | G2 giữ form B, ĐP1 đóng đợt ở phiên khác, G2 gửi | G2 · thông báo/Đăng ký. ĐP1 · Quản lý đợt B. | Form cũ nhận lỗi từ server, số hồ sơ không tăng. Kết quả áp dụng cả khi hết hạn theo giờ server. |
| **02-09 · Đăng ký lại sau khi hủy, khi đợt còn nhận** | G1 · hồ sơ B đã hủy trước khi phân bổ | G1 · Đăng ký hiện tại. ĐP1 · Quản lý đợt B. | Cùng người và đợt có duy nhất một hồ sơ hiệu lực. Hồ sơ quay lại `PENDING`, được ghi nhận mốc đủ thông tin mới và cần được xét lại. |

## 03. Xét điều kiện, phân bổ và cấp lại

| Ca và yêu cầu | Tài khoản thao tác | Tài khoản đối chiếu và nơi xem | Dữ liệu mong đợi |
| --- | --- | --- | --- |
| **03-01 · Xét đạt trước giờ phân bổ** | ĐP1 xét A1, A2, A3 sau khi đủ thông tin | ĐP1 · Quản lý đợt. G1 và G2 · chi tiết đăng ký. | ĐP1 không còn nút Xét điều kiện trên ba hồ sơ vừa xét. A1, A2 còn `PENDING` và chi tiết báo đã xét đạt, đang chờ phân bổ. Mốc đủ thông tin giữ nguyên, chưa có vé. |
| **03-02 · Từ chối, chưa xét, hoặc còn thiếu thông tin** | ĐP1 từ chối A4, để A5 chưa xét. Dùng B để thử duyệt khi còn thiếu. | ĐP1 · danh sách hồ sơ. Chủ A4 hoặc A5 nếu hồ sơ thử gắn tài khoản · Đăng ký. | A4 là Không đủ điều kiện (`REJECTED`), A5 vẫn `PENDING`. Hồ sơ B còn thiếu không thể được xét đạt. Cả ba không sinh vé khi phân bổ. |
| **03-03 · Chặn phân bổ trước giờ hoặc sau giờ chốt** | ĐP1 · đợt B | ĐP1 · Quản lý đợt. Chủ hồ sơ B · Đăng ký. | Số đã sắp xếp và số vé giữ nguyên. Hồ sơ đủ điều kiện tiếp tục ở trạng thái cũ. |
| **03-04 · Phân bổ 2 suất cho 3 hồ sơ của A** | ĐP1 trong khung phân bổ | ĐP1 · Quản lý đợt. G1, G2 · Đăng ký. | A1 và A2 là `ALLOCATED`, mỗi hồ sơ có một vé. A3 là `WAITING`, chưa có vé. Đã sắp xếp bằng 2, đã trao bằng 0. A4 và A5 giữ kết quả 03-02. |
| **03-05 · Kiểm tra thứ tự khi bằng mốc và khi đủ 35 hồ sơ** | ĐP1 · hai đợt B độc lập | ĐP1 · Quản lý đợt. Chủ các hồ sơ mốc · Đăng ký. | Khi cùng mốc đủ thông tin, số tiếp nhận nhỏ hơn được cấp trước. Với 35 hồ sơ đủ điều kiện và 30 suất, 30 hồ sơ được cấp, 5 hồ sơ chờ và chỉ 30 vé được sinh. |
| **03-06 · Xét đạt sau lượt đầu** | ĐP1 · hồ sơ B đã đủ thông tin đúng hạn nhưng chưa xét | ĐP1 · hàng chờ. Chủ hồ sơ B · Đăng ký. | Hồ sơ vào `WAITING` theo mốc đủ thông tin gốc, chưa có mã. Các vé đã cấp giữ nguyên. Khi có chỗ trống, ca cấp lại chọn đúng đầu hàng chờ mới. |
| **03-07 · Hủy đúng hạn và cấp lại A3** | G2 hủy A2, ĐP1 cấp lại trước giờ chốt | G2 · Lịch sử. ĐP1 · Quản lý đợt. G1 · mã A1. TN1 · kiểm tra mã A2 trong khung phát. | A2 thành `CANCELLED`, vé cũ mất hiệu lực, số đã sắp xếp về 1. Sau cấp lại, A3 thành `ALLOCATED`, có mã riêng để ĐP1 giao tại bàn. Số đã sắp xếp về 2. Vé A1 giữ nguyên. |
| **03-08 · Hủy quá hạn, cấp lại khi không còn chỗ hoặc hết giờ** | Chủ hồ sơ B thử hủy quá hạn. ĐP1 thử cấp lại trong từng tình huống. | Chủ hồ sơ B · Đăng ký. ĐP1 · Quản lý đợt B. | Các thao tác bị từ chối. Trạng thái, vé, số đã sắp xếp và thứ tự chờ giữ nguyên. |
| **03-09 · Phân bổ lặp hoặc hai phiên tranh suất cuối** | ĐP1 ở hai phiên · đợt B | ĐP1 ở hai phiên · Quản lý đợt. Chủ hồ sơ thắng và chờ · Đăng ký. | Phân bổ lần đầu chỉ có một kết quả hiệu lực. Hai yêu cầu cấp lại với một chỗ trống chỉ tạo thêm một vé đúng hồ sơ đầu hàng. |

## 04. Trạng thái và mã nhận

| Ca và yêu cầu | Tài khoản thao tác | Tài khoản đối chiếu và nơi xem | Dữ liệu mong đợi |
| --- | --- | --- | --- |
| **04-01 · Đọc trạng thái ở từng mốc** | ĐP1 xét và phân bổ, G2 hủy theo mục 03 | G1, G2 hoặc chủ hồ sơ B · Đăng ký/Lịch sử. ĐP1 · Quản lý đợt. | Chờ xét và đã xét đạt chờ phân bổ có nội dung tương ứng nhưng chưa có mã. Danh sách chờ, Không đủ điều kiện và Đã hủy đều không có mã dùng được. Hồ sơ Đã nhận và Đã hủy có trong Lịch sử. |
| **04-02 · Vé hợp lệ đúng hồ sơ và đúng đợt** | ĐP1 cấp A1, G1 mở và sao chép mã | G1 · chi tiết vé. ĐP1 · Quản lý đợt A. TN1 · cửa sổ kiểm tra trong giờ phát. | Cùng mã A1 ở G1 và ĐP1. QR giải ra đúng mã ngắn đã sao chép, vé hiện đúng ngày, giờ và điểm phát. TN1 kiểm tra ra đúng người nhận và đợt A. Tải lại giữ mã cũ. |
| **04-03 · Hàng chờ chuyển sang có mã** | ĐP1 cấp lại cho chủ hồ sơ B đang chờ | Chủ hồ sơ B · Đăng ký. ĐP1 · Quản lý đợt. | Trước cấp lại chỉ có trạng thái Danh sách chờ. Sau cấp lại có Được nhận, một vé và mã khác vé đã hủy trước đó. |
| **04-04 · Giới hạn xem hồ sơ và vé** | ĐP1 cấp A1 và A3 | G1, G2 · Đăng ký. ĐP1 và ĐP2 · Quản lý đợt. | G1 thấy A1, G2 không thấy vé hoặc thông tin A1. ĐP1 thấy mã A3 để bàn giao, ĐP2 không có quyền xem danh sách A. Hồ sơ hộ A3 không hiện trong Đăng ký của G1 hoặc G2. |

## 05. Kiểm tra mã và giao suất

| Ca và yêu cầu | Tài khoản thao tác | Tài khoản đối chiếu và nơi xem | Dữ liệu mong đợi |
| --- | --- | --- | --- |
| **05-01 · Kiểm tra mã hợp lệ và chọn Chưa giao** | TN1 · vé A1 trong khung phát | TN1 · Phát suất/Đã trao. G1 · vé A1. ĐP1 · Báo cáo. | Màn xác nhận hiện đúng người, đợt và 1 suất. Đã trao vẫn 0, chưa trao vẫn 2. A1 giữ `ALLOCATED` và mã còn hiệu lực. |
| **05-02 · Xác nhận đã giao một suất** | TN1 · A1 | TN1 · Đã trao. G1 · Lịch sử. ĐP1 · Quản lý/Báo cáo đợt A. | Có đúng một lượt mới với giờ giao. A1 chuyển Đã nhận (`RECEIVED`) và mã không còn dùng được. Đã trao từ 0 lên 1, chưa trao từ 2 xuống 1. Đã sắp xếp vẫn là 2 vì bao gồm lượt đã giao. |
| **05-03 · Tra lại mã đã dùng hoặc đã hủy** | TN1 · A1 và A2 sau 05-02 | TN1 · Phát suất/Đã trao. G1 và G2 · Lịch sử. ĐP1 · Báo cáo. | Cả hai mã bị chặn. A1 vẫn Đã nhận, A2 vẫn Đã hủy. Tổng đã trao giữ 1. |
| **05-04 · Từ chối mã sai, sai đợt hoặc ngoài giờ** | TN1 · đợt B | TN1 · Phát suất. ĐP1 · Báo cáo. Chủ vé B · Đăng ký. | Mỗi trường hợp báo mã sai đợt/không hợp lệ hoặc ngoài khung giờ. Số đã trao giữ nguyên. Vé đúng nhưng hết giờ bị từ chối giao dù hồ sơ vẫn hiển thị Được nhận nếu đợt chưa có cơ chế chốt. |
| **05-05 · Tài khoản phát suất ngoài phạm vi** | TN2 và TN1 · so sánh đợt A | TN2 và TN1 · danh sách Phát suất. ĐP1 · Báo cáo. | TN2 không có đợt A để mở luồng xác nhận. TN1 thấy A. Tổng lượt giao không thay đổi do lần đối chiếu quyền. |
| **05-06 · Hai phiên xác nhận cùng một mã** | TN1 ở hai phiên · cùng vé B | TN1 cả hai phiên · Đã trao. Chủ vé B · Lịch sử. ĐP1 · Báo cáo. | Một lượt giao duy nhất. Phiên đến sau nhận kết quả lượt đã ghi nhận. Số đã trao tăng 1 và chủ vé thấy một hồ sơ Đã nhận. |
| **05-07 · Hai mã tranh suất thực chuẩn bị cuối** | TN1 ở hai phiên · hai vé B hợp lệ | TN1 · Phát suất/Đã trao. Hai chủ vé B · Đăng ký/Lịch sử. ĐP1 · Báo cáo. | Một hồ sơ thành Đã nhận, hồ sơ còn lại giữ Được nhận và nhận thông báo hết suất thực chuẩn bị khi kiểm tra/giao. Tổng đã trao tăng đúng 1, chưa trao về 0. |
| **05-08 · Đối chiếu khi mất phản hồi lúc xác nhận** | TN1 · đợt B | TN1 · Đã trao sau khi có mạng. Chủ vé B · Lịch sử. ĐP1 · Báo cáo. | App báo chưa xác định ở lần mất phản hồi. Đối chiếu lại xác nhận rằng lượt đã lưu trước đó hoặc lưu đúng một lượt mới. Kết quả cuối chỉ có một lượt và một vé đã dùng. |
| **05-09 · Tranh chấp giữa hủy và giao** | Chủ vé B và TN1, với fixture có cả hai thao tác còn hợp lệ | Chủ vé B · Đăng ký/Lịch sử. TN1 · Đã trao. ĐP1 · Quản lý đợt. | Nếu hủy được lưu trước, vé mất hiệu lực và có 0 lượt giao. Nếu giao được lưu trước, hủy bị từ chối và có đúng 1 lượt giao. Nếu không có mốc giờ chồng nhau trên fixture hiện tại, ghi Bị chặn. |

## 07. Cam kết và xác nhận nguồn

Các số áp dụng cho cùng đợt C theo thứ tự bên dưới. Ca thử sai hoặc đối chiếu quyền dùng dữ liệu giữ nguyên trước và sau.

| Ca và yêu cầu | Tài khoản thao tác | Tài khoản đối chiếu và nơi xem | Dữ liệu mong đợi |
| --- | --- | --- | --- |
| **07-01 · Cam kết 10 suất chờ xác nhận** | NH1 gửi C1 | NH1 · Cam kết. ĐP1 · Quản lý đợt C. G1 · Chi tiết. | Một cam kết C1 đề nghị 10, trạng thái Chờ xác nhận (`PENDING`). ĐP1 thấy cam kết 10 và xác nhận 0, G1 thấy xác nhận 0. Thực chuẩn bị vẫn 0. |
| **07-02 · Cam kết thiếu liên hệ, chưa đồng ý hoặc số sai** | NH1 hoặc NH2 · dùng tài khoản/đợt thử riêng cho liên hệ thiếu | Cùng nhà hảo tâm · form/Cam kết. ĐP1 · Quản lý đợt. | App chỉ ra lý do, liên hệ thiếu dẫn tới sửa thông tin. Số 0, 1.001 hoặc thiếu đồng ý bị từ chối. Đợt và danh sách giữ nguyên. |
| **07-03 · Gửi lại cùng cam kết khi chưa biết kết quả** | NH1 · cùng bản nháp C1 của 07-01 khi mất phản hồi | NH1 · Cam kết. ĐP1 · Quản lý đợt C. | Chỉ có một C1, cam kết 10 và xác nhận 0. Gửi cam kết mới có chủ ý là ca khác với gửi lại cùng bản nháp. Nếu C1 đã có phản hồi thành công trước khi mô phỏng, chạy ca trên một đợt riêng có cùng bộ số ban đầu. |
| **07-04 · Xác nhận một phần 3 trong 10** | ĐP1 duyệt C1 | NH1 · Cam kết. ĐP1 · Quản lý đợt. G1 · Chi tiết. | C1 hiện Xác nhận một phần (`PARTIALLY_CONFIRMED`), đề nghị 10, xác nhận 3. Tổng cam kết vẫn 10, nguồn tự chuẩn bị 0, tổng xác nhận 3, thực chuẩn bị 0. G1 thấy xác nhận 3. |
| **07-05 · Duyệt lại cùng kết quả hoặc vượt số đề nghị** | ĐP1 · C1 | NH1 · Cam kết. ĐP1 · Quản lý đợt. | Lưu lại cùng trạng thái, số 3 và cùng ghi chú giữ nguyên tổng 3 và một cam kết. Xác nhận 0 hoặc 11 bị chặn. |
| **07-06 · Cộng 2 suất tự chuẩn bị** | ĐP1 cập nhật tự chuẩn bị 2 và thực chuẩn bị 4 | ĐP1 · Quản lý/Báo cáo. NH1 · Đồng hành. G1 · Chi tiết. TN1 · Phát suất. | C1 vẫn 10 đề nghị, 3 được xác nhận. Đợt có 2 tự chuẩn bị + 3 từ cam kết = 5 xác nhận, thực chuẩn bị 4. Thử thực chuẩn bị 6 bị từ chối. |
| **07-07 · Chờ duyệt cam kết mới và cách ly tài khoản** | NH2 gửi C2 đề nghị 4, chọn mong muốn theo tuần | NH2 và NH1 · Cam kết. ĐP1 và ĐP2 · Quản lý đợt. | C2 ở `PENDING`, hiển thị đúng đợt và tần suất, chưa phát sinh cam kết định kỳ tự động. NH2 thấy C2, NH1 chỉ thấy C1. ĐP1 thấy cả hai, ĐP2 không thấy danh sách C. Tổng cam kết 14, xác nhận vẫn 5. |
| **07-08 · Chạy lại phân bổ với tổng nguồn từ cam kết** | ĐP1 phân bổ 6 hồ sơ đã xét đạt khi C2 còn chờ | ĐP1 · Quản lý đợt. Chủ hồ sơ thử · Đăng ký. | Cấp đúng 5 vé, 1 hồ sơ vào hàng chờ. Số thực chuẩn bị vẫn 4. Cam kết 4 đang chờ duyệt chỉ góp vào tổng cam kết. |
| **07-09 · Chặn giảm nguồn dưới số đã cấp** | ĐP1 · đợt C sau 07-08 | ĐP1 · Quản lý đợt. NH1 · Cam kết. Chủ hồ sơ thử · Đăng ký. | Giảm tự chuẩn bị từ 2 xuống 1 hoặc giảm phần duyệt C1 từ 3 xuống 2 sẽ làm tổng còn 4 và bị từ chối. Tổng vẫn 5, thực chuẩn bị 4 và 5 vé giữ nguyên. |
| **07-10 · Xác nhận đủ 4 trước khi cấp lại** | ĐP1 duyệt đủ C2 | NH2 · Cam kết. ĐP1 · Quản lý đợt. G1 và NH1 · chỉ số công khai của đợt. | C2 thành Đã xác nhận (`CONFIRMED`), đề nghị 4 và duyệt 4. Cam kết vẫn 14, tổng xác nhận lên 9, thực chuẩn bị vẫn 4. Hồ sơ đang chờ giữ nguyên tới khi ĐP1 cấp lại. |
| **07-11 · Từ chối và kiểm tra lý do** | NH1 gửi C3 đề nghị 6, ĐP1 từ chối C3 | NH1 · Cam kết. ĐP1 · Quản lý đợt. NH2 · Cam kết. | Sau gửi, cam kết lên 20, xác nhận vẫn 9. Bỏ trống lý do từ chối bị chặn. Từ chối hợp lệ giữ dòng C3 với trạng thái `REJECTED` và lý do. Tổng cam kết về 14, xác nhận vẫn 9. NH2 không thấy C3. |
| **07-12 · Hai phiên chỉnh cùng một cam kết** | ĐP1 ở hai phiên cùng mở C2 khi đang duyệt 4. Phiên đầu lưu 3, phiên sau gửi 2 từ dữ liệu cũ. | ĐP1 cả hai phiên · Quản lý đợt. NH2 · Cam kết. | Sau lượt đầu, phiên sau được yêu cầu làm mới. NH2 thấy C2 được duyệt 3/4. Tổng cam kết vẫn 14, tổng xác nhận còn 8 và thực chuẩn bị vẫn 4. |
| **07-13 · Đợt lưu trữ và quyền xét cam kết** | NH1, ĐP2 · đối chiếu phạm vi | NH1 · Đồng hành/Cam kết. ĐP2 · Đợt hỗ trợ. ĐP1 · Quản lý đợt C. | Đợt lưu trữ `c0` không có luồng gửi cam kết. NH1 không có thao tác xét, ĐP2 không quản lý C. Cam kết và tổng nguồn C không thay đổi. |

## 08. Đối chiếu số liệu và báo cáo đang có

| Ca và yêu cầu | Tài khoản thao tác | Tài khoản đối chiếu và nơi xem | Dữ liệu mong đợi |
| --- | --- | --- | --- |
| **08-01 · Năm chỉ số của A trước và sau khi giao** | ĐP1 lưu nguồn ở 01-06, TN1 giao A1 ở 05-02 | ĐP1 · Báo cáo A. TN1 · Phát suất. G1 · Lịch sử. | Trước giao **0 / 2 / 2 / 0 / 2**. Sau giao **0 / 2 / 2 / 1 / 1**, theo thứ tự cam kết, xác nhận, thực chuẩn bị, đã trao, chưa trao. TN1 thấy 2/1/1 ở ba chỉ số phát suất. G1 thấy A1 Đã nhận. |
| **08-02 · Sửa thực chuẩn bị trong giới hạn** | ĐP1 · A sau 08-01, lưu thực chuẩn bị 1 | ĐP1 · Báo cáo. TN1 · Phát suất. G1 · Lịch sử. | A thành **0 / 2 / 1 / 1 / 0**. Thử giảm thực chuẩn bị xuống 0 hoặc tăng lên 3 bị chặn. Lượt giao, mã đã dùng và trạng thái Đã nhận giữ nguyên. |
| **08-03 · Phiên khác mở báo cáo và quyền cập nhật** | ĐP1 lưu ghi chú tổng hợp của A | ĐP1 · Báo cáo. ĐP2 · Báo cáo. NH1, NH2 · Kết quả. | ĐP1 đọc lại đúng ghi chú. ĐP2 không có báo cáo A để chỉnh. Nhà hảo tâm không chọn được báo cáo A đang hoạt động trong Kết quả. |
| **08-04 · Báo cáo lịch sử mẫu** | NH1 xem `c0` | NH2 · Kết quả. G1 · Kết quả nếu chỉ có một đợt lưu trữ. ĐP1 · Báo cáo `c0`. | Các tài khoản xem cùng đợt thấy **40 / 30 / 30 / 28 / 2** và ghi chú tổng hợp của seed. Báo cáo không chứa danh sách người nhận, thông tin liên hệ người nhận hoặc mã vé. |

## Nghiệm thu các tính năng sau MVP

Đối chiếu bản đang kiểm thử với yêu cầu của từng ca. Khi dùng bản MVP cũ, ghi **Chưa hỗ trợ trên bản thử** nếu thiếu luồng tương ứng. [Kết quả theo nhánh và môi trường](QA.md)

| Ca và yêu cầu | Tài khoản thao tác | Tài khoản đối chiếu và nơi xem | Dữ liệu mong đợi khi có tính năng |
| --- | --- | --- | --- |
| **[CT-01 · Cấu hình lịch, điểm phát và đầu mối của đợt](DEV/CT-01_CAU_HINH_DOT_HO_TRO.md)** | ĐP1 | G1 · Chi tiết. TN1 · đợt được giao. | Hiển thị đúng từng mốc đã cấu hình, điểm phát và đầu mối thực tế. |
| **[CT-02 · Đăng ký hộ khi người nhận không có điện thoại](DEV/CT-02_DANG_KY_HO_KHONG_DIEN_THOAI.md)** | ĐP1 | ĐP1 · Quản lý đợt. Người nhận đối chiếu tại bàn hỗ trợ. | Hồ sơ lưu phương thức hẹn nhận kết quả tại bàn và có thể chuyển mã sau cấp. |
| **[CT-03 · Thông báo kết quả trong app](DEV/CT-03_THONG_BAO_KET_QUA.md)** | ĐP1 xét, phân bổ, cấp lại hoặc thay đổi lịch. G1 hủy. | Chủ hồ sơ · hộp thông báo và Đăng ký | Thông báo thuộc đúng hồ sơ, nội dung khớp trạng thái hoặc lịch mới. |
| **[CT-04 · Quét QR bằng camera](DEV/CT-04_QUET_QR_GIAO_SUAT.md)** | TN1 | TN1 · Phát suất. Chủ vé · Đăng ký/Lịch sử. | Quét đúng QR của đợt xác minh được cùng vé như nhập mã ngắn. Kiểm tra mã giữ nguyên số đã giao. |
| **[CT-05 · Đóng đợt, phân loại hồ sơ và chốt báo cáo](DEV/CT-05_DONG_DOT_VA_CHOT_BAO_CAO.md)** | ĐP1 sau giờ phát | ĐP1 · Đối chiếu. Chủ hồ sơ · Lịch sử. TN1 · Phát suất. | Hồ sơ đã cấp nhưng chưa đến nhận thành `NOT_COLLECTED`, hồ sơ còn chờ hoặc treo thành `EXPIRED`, vé chưa dùng bị thu hồi. Chốt lặp giữ một bản chốt. Ví dụ 30 suất chuẩn bị, 29 lượt được cấp, 28 lượt giao thì có 2 suất chưa trao và 1 người không đến. |
| **[CT-06 · Công bố báo cáo và kiểm tra quyền](DEV/CT-06_CONG_BO_BAO_CAO.md)** | ĐP1 công bố, ĐP2 thử thao tác ngoài phạm vi | NH1, NH2 · Kết quả. ĐP1 · Báo cáo. | Trước công bố nhà hảo tâm chưa thấy báo cáo. Sau công bố hai nhà hảo tâm thấy cùng số tổng hợp và ghi chú công khai, dữ liệu người nhận nằm ngoài báo cáo. ĐP2 không được chốt hoặc công bố thay ĐP1. |
| **[CT-07 · Điều chỉnh sau chốt](DEV/CT-07_DIEU_CHINH_SAU_CHOT.md)** | ĐP1 | ĐP1 · lịch sử điều chỉnh. NH1 · báo cáo công khai. | Có người sửa, lý do, thời điểm và dữ liệu trước/sau. Bản chốt cũ và lượt giao nguồn còn truy được. |

Các luồng chính đã kiểm tra trên Android với Supabase QA cục bộ ngày 09/12/2026

- [x] CT-04 Quét vé, quay lại khi chưa giao và xác nhận đúng một lượt giao.
- [x] CT-05 Đóng đợt, tạo bản chốt riêng và đối chiếu vé hết hiệu lực trong Lịch sử.
- [x] CT-06 Công bố báo cáo, kiểm tra màn Kết quả bằng hai tài khoản nhà hảo tâm.
- [x] CT-07 Điều chỉnh ghi chú, đối chiếu lịch sử và công bố phiên bản mới.

## Hồi quy demo trên cùng thiết bị

Chạy ba ca này nếu bản bàn giao có nút **Trải nghiệm demo**. Các vai trò trong demo được chọn trực tiếp trên thiết bị.

| Ca và yêu cầu | Vai trò thao tác | Vai trò đối chiếu và nơi xem | Dữ liệu mong đợi |
| --- | --- | --- | --- |
| **DM-01 · Lưu trạng thái demo khi mở lại app** | Gia đình demo gửi hồ sơ. Điều phối demo xét, phân bổ và sửa nguồn hợp lệ. | Gia đình và Điều phối demo · Đăng ký/Quản lý đợt sau khi mở lại app. | Hồ sơ, kết quả xét, mã đã cấp và số nguồn giữ đúng giá trị trước khi đóng app. Số thực chuẩn bị vượt xác nhận bị chặn. |
| **DM-02 · Giao mã mẫu và chặn dùng lại** | Tình nguyện demo · `BC0013` trên dữ liệu demo vừa khôi phục | Tình nguyện · Đã trao. Gia đình demo · Lịch sử. Điều phối demo · Báo cáo. | Đã trao tăng 1 lần, Gia đình demo thấy Đã nhận. Nhập lại mã giữ nguyên số đã trao. |
| **DM-03 · Phân biệt dữ liệu demo và Supabase** | Điều phối demo tạo đợt mang tên riêng | ĐP1, G1 · bản kết nối Supabase, sau đó quay lại demo. | Đợt mới chỉ hiện trên demo của thiết bị thử. Danh sách đợt kết nối không có bản ghi đó. |

Khi bàn giao kết quả ca lỗi, ghi mã ca, tài khoản thao tác, tài khoản đối chiếu, mã dữ liệu thử, kỳ vọng và giá trị thực tế của hai phía. Đính kèm ảnh nếu có và ghi thời điểm server đối với lỗi về hạn. Một ca đối chiếu nhiều tài khoản chỉ đạt khi các màn được liệt kê cùng phản ánh đúng dữ liệu.
