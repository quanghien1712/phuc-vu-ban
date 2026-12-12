# Đặc tả triển khai hệ thống quản lý phục vụ bàn

**Căn cứ** [PTTKv2.pdf](PTTKv2.pdf), chương 1–3. Mục 1.6 xác định quy tắc nghiệp vụ và phân quyền, mục 2.3 mô tả hành vi, mục 2.5 quy định chuyển trạng thái và mục 3.4 định nghĩa dữ liệu. Các hình 3.19–3.35 của mục 3.5 là chuẩn nghiệm thu về chức năng, nhóm thông tin và bố cục chính. Các ca ở chương 4 cần đối chiếu lại trước khi sử dụng. Khi tài liệu có hai cách hiểu dẫn đến kết quả nghiệp vụ khác nhau, ghi rõ vị trí, phương án và ảnh hưởng để chốt trước khi triển khai nhánh đó.

## 1. Mục tiêu và phạm vi

Xây mới ứng dụng web nội bộ cho một nhà hàng, phục vụ 30 bàn, 178 khách và 20 thiết bị đồng thời theo tải thiết kế. Năm vai trò sử dụng ứng dụng trong cùng một ca, từ đặt bàn, phục vụ, chế biến đến thu tiền, dọn bàn và chốt ca. Khách hàng liên hệ và thanh toán qua nhân viên. Dữ liệu demo là dữ liệu giả.

Phạm vi hoàn chỉnh gồm FR01–FR21 của bảng 1.24, 28 use case của bảng 2.2 và 14 quy tắc BR01–BR14. Bản demo dùng xác nhận VietQR thủ công và mô phỏng phát hành XML/PDF. Khi cần phát hành thật, cấu hình nhà cung cấp và kiểm thử tích hợp là một phần nghiệm thu riêng của FR21.

## 2. Kiến trúc và công nghệ

| Lớp | Lựa chọn triển khai |
| --- | --- |
| Giao diện | React, TypeScript, Vite. Giao diện tiếng Việt, định dạng thời gian và VND theo `vi-VN`. |
| Máy chủ | Java 21, Spring Boot, Maven Wrapper, Spring Security, REST API và SSE. Một ứng dụng chia mô-đun theo nghiệp vụ. |
| Dữ liệu | PostgreSQL 17, Spring Data JPA và Flyway. Migration SQL tạo lược đồ, khóa và các chỉ mục có điều kiện. |
| Môi trường | Docker Compose. Khi phát triển, Vite proxy `/api` tới backend. Bản demo phục vụ frontend đã build và `/api` qua cùng một origin trong LAN. |
| Kiểm thử | JUnit 5 và Testcontainers với PostgreSQL cho migration, giao dịch và tình huống tranh chấp. Kiểm tra luồng nhiều vai trò bằng các phiên trình duyệt độc lập. |

Cấu trúc dự kiến gồm `backend/`, `frontend/` và `compose.yaml` ở thư mục gốc. Backend chia theo nhóm tài khoản, đặt bàn và sơ đồ bàn, thực đơn, order và bếp, thanh toán và phê duyệt, đối soát. Trong mỗi mô-đun, HTTP xử lý xác thực và dữ liệu vào, lớp nghiệp vụ quyết định chuyển trạng thái và mở giao dịch, lớp dữ liệu thực hiện truy vấn và khóa cần thiết. Màn hình truy cập API qua DTO. Dữ liệu do PostgreSQL lưu là nguồn trạng thái của các thiết bị.

Giờ nghiệp vụ là `Asia/Ho_Chi_Minh`. Lưu thời điểm phát sinh dưới dạng có múi giờ trong PostgreSQL và trả qua API theo ISO 8601. Ngày, khung giờ hẹn, ca và khuyến mãi được xét theo giờ nhà hàng. Đồng hồ máy chủ xác định thời điểm giao dịch, giữ bàn, khóa phiên và phê duyệt.

## 3. Ma trận vai trò, màn hình và use case

| Vai trò | Màn hình và thao tác |
| --- | --- |
| Tất cả | MH40 đăng nhập **UC01**. Menu tài khoản đăng xuất **UC02**, đổi mật khẩu **UC03**. |
| Lễ tân | MH01 tra cứu lịch, sửa/hủy phiếu **UC16** và check-in **UC17**. MH02 lập phiếu hoặc sửa thông tin **UC15, UC16**. MH10 xem sơ đồ bàn **UC18**. |
| Phục vụ | MH10 mở bàn **UC04**, giao món **UC09**, yêu cầu thanh toán **UC10**, báo đã dọn **UC11**. MH11 gọi món **UC05**, xác nhận giao món **UC09** và yêu cầu thanh toán **UC10**. MH21 hủy/đổi hoặc đề nghị miễn phí **UC06**. MH41/MH42 chuyển/gộp bàn **UC08**. MH10 gửi đề nghị khách bỏ về theo **UC19 (7c)**. |
| Bếp | MH20 xem danh sách **UC12**, bắt đầu và hoàn tất món **UC13**, báo hết hoặc mở lại **UC14**. |
| Thu ngân | MH30 thanh toán và lịch sử **UC19**, lập hóa đơn **UC20**, áp khuyến mãi **UC22**, gửi đề nghị hủy và mở chứng từ thay thế theo **UC25**. MH32 in **UC23**. MH34 lập đối soát **FR20**. |
| Quản lý | MH22 duyệt hủy **UC07** và miễn phí **UC06 (4b)**. MH33 duyệt giảm giá **UC24**, hủy hóa đơn **UC25**, đóng order **UC10 (3b), UC19 (3a, 7c)**. MH34 xác nhận chốt ca **FR20**. MH03 quản lý thực đơn **UC26**, MH04 quản lý bàn và khu vực **UC27**, MH05 quản lý nhân viên **UC28**, MH06 thống kê doanh thu **UC29**. |

Mỗi nhân viên có đúng một vai trò. Màn hình hiển thị thao tác theo vai trò, trạng thái và ngữ cảnh. API kiểm tra quyền cho mọi thao tác và giới hạn dữ liệu SSE theo quyền đọc. Quản lý có quyền quyết định theo từng nhánh được giao. Lễ tân chỉ xem sơ đồ ở MH10. Phục vụ nhận kết quả yêu cầu trên màn hình đã gửi.

Giữ cấu trúc thao tác trên màn hình rộng như các hình trong báo cáo. Có thể cải tiến kiểu chữ, màu, khoảng cách, điều hướng và cách xếp cột trên màn hình hẹp nếu vẫn tìm được đầy đủ thông tin và thao tác. Mỗi nút trong luồng nghiệm thu phải mở đúng màn hình hoặc gửi lệnh tới API và phản ánh kết quả đã lưu. Hiển thị lý do khi thao tác bị chặn và giữ phân quyền, phản hồi và tiêu chí NFR08. Hình và mô tả trong báo cáo có thể cập nhật theo bản chạy sau khi hoàn thiện.

| Màn hình | Bố cục và nội dung tối thiểu cần kiểm tra |
| --- | --- |
| MH01–MH02 | Lịch theo ngày và danh sách phiếu cạnh lịch. Tìm khách, đổi ngày, thêm phiếu, xem/sửa/hủy/check-in. Form có ngày giờ, số người, khu vực, bàn, tên, điện thoại và ghi chú. Hiện rõ bàn trùng lịch hoặc thiếu chỗ. |
| MH03 | Danh mục và bảng món cạnh nhau. Thêm/sửa danh mục, thêm/sửa món, giá, đơn vị và trạng thái bán. |
| MH04 | Lọc theo khu vực, sơ đồ trạng thái bàn và chi tiết bàn đã chọn. Thêm/sửa khu vực, bàn, số chỗ và vị trí. |
| MH05–MH06 | Danh sách nhân viên cạnh form chỉnh sửa, có tìm kiếm, tạo tài khoản, vai trò và khóa. Báo cáo theo khoảng ngày với tổng doanh thu, số hóa đơn, tiền mặt, chuyển khoản và bảng số liệu theo ngày. |
| MH10–MH11 | Lưới bàn theo khu vực, bộ lọc sáu trạng thái và bảng thao tác bên phải. Thực đơn có tìm nhanh và lọc danh mục, cạnh order với lượt mới, món đã gửi, trạng thái và tổng. |
| MH20–MH22 | Bếp có ba cột Chờ, Đang làm, Xong, lọc theo bàn và khu vực, thao tác hết/mở lại món. Hộp thoại món có lý do, số lượng và hành động theo trạng thái. Quản lý có hàng chờ và chi tiết yêu cầu duyệt, kèm lý do quyết định. |
| MH30–MH34 | Hàng chờ bàn, chi tiết hóa đơn và vùng khuyến mãi/thanh toán. Có tiền mặt, VietQR, kết hợp, thông tin hóa đơn điện tử, lịch sử, bản in K80, duyệt ngoại lệ và đối soát chốt ca. |
| MH40–MH42 | Đăng nhập và phân luồng theo vai trò. Hộp thoại chuyển/gộp có lưới bàn, trạng thái/sức chứa, bàn đã chọn, lý do không chọn được và nút xác nhận. |

## 4. Hành vi nghiệp vụ

### 4.1. Tài khoản, đặt bàn và mở bàn

- **UC01–UC03, UC28, BR14.** Đăng nhập thành công mở màn hình của vai trò và đặt lại bộ đếm sai. Sai tên hoặc mật khẩu trả thông báo chung. Lần sai thứ năm liên tiếp khóa tạm 15 phút. Khi hết hạn, lần thử tiếp theo bắt đầu với bộ đếm đã đặt lại. Khóa do quản lý đặt có trạng thái riêng. Phiên hết hạn sau 30 phút không có thao tác. Khi chủ động đăng xuất còn nháp gọi món, hỏi lại người dùng. Đổi mật khẩu cần mật khẩu cũ đúng và mật khẩu mới khác mật khẩu cũ, dài ít nhất 8 ký tự, hai lần nhập khớp nhau.
- **UC15–UC18, BR03, BR12.** Lễ tân tìm bàn đủ chỗ theo thời gian và khu vực, nhập tên và số điện thoại, lưu phiếu đã xác nhận và nhận mã phiếu. Kiểm tra giờ hẹn trong giờ mở cửa, sức chứa và trùng lịch cả lúc truy vấn lẫn lúc ghi. Hai lượt đặt còn hiệu lực của cùng bàn phải cách nhau ít nhất 2 giờ. Từ 30 phút trước giờ hẹn, giữ bàn nếu bàn Trống. Nếu lập phiếu trong khoảng giữ bàn, cập nhật ngay khi lưu. Quá 15 phút sau giờ hẹn, phiếu chưa check-in chuyển Không đến và chỉ giải phóng bàn nếu đang giữ cho chính phiếu đó. Sửa/hủy chỉ áp dụng cho phiếu Đã xác nhận. Hủy ghi lý do, sửa kiểm tra lại lịch và trạng thái giữ bàn trong cùng giao dịch.
- **UC17, UC04, BR01–BR03.** Check-in đúng phiếu trong thời gian giữ bàn chỉ cập nhật phiếu. Phục vụ mở bàn sau khi khách ngồi, từ bàn Trống hoặc Đã đặt có phiếu đã check-in đúng bàn. Kiểm tra sức chứa và tạo một order Đang mở cùng giao dịch chuyển bàn sang Có khách. Lưu số khách, người mở, giờ mở và liên kết phiếu nếu có.

### 4.2. Gọi món, bếp, giao món và ngoại lệ

- **UC05, BR01, BR02, BR11.** Mỗi lượt gọi đã xác nhận có UUID `ma_gui`. Máy chủ ghi `luot_gui_bep` cùng các dòng hợp lệ trong một giao dịch, lưu đơn giá tại thời điểm gọi và kết quả từng dòng. Lượt hợp lệ mà toàn bộ món vừa hết vẫn lưu kết quả và cảnh báo, không phát sinh dòng bếp. Lượt mới cần bàn Có khách, order Đang mở và món đủ điều kiện bán. Gọi thêm dùng mã mới trên cùng order. Nếu gửi lại đúng mã, người gửi và nội dung, trả kết quả ban đầu trước khi xét trạng thái hiện tại của order, kể cả order đã đóng. Nếu trùng mã mà khác người hoặc nội dung, từ chối và giữ nguyên dữ liệu.
- **UC12–UC14 và UC09.** Bếp xem các dòng Chờ, Đang làm, Xong, sắp theo giờ gửi và thấy số bàn, ghi chú, cảnh báo hủy. Bắt đầu và hoàn tất là hai lệnh riêng, lưu riêng người và giờ. Báo hết qua UC14 dừng nhận lượt gọi mới và đổi các dòng Chờ của món đó trong order đang mở sang Hết món. Dòng đang chế biến chỉ xử lý hết theo nhánh tương ứng của UC13. Mở lại cho phép gọi mới, các dòng Hết món đã ghi vẫn giữ trạng thái. Phục vụ xác nhận giao từ Xong sang Đã phục vụ và lưu người, giờ giao. Mỗi lệnh UC13 có UUID. Khi gửi lại, trả kết quả thao tác đã ghi kèm trạng thái hiện hành của dòng.
- **UC06–UC07, BR04.** Phục vụ hủy trực tiếp món Chờ có lý do. Món Đang làm chỉ hủy sau khi quản lý duyệt. Với hủy một phần, giữ số lượng ban đầu trong nội dung thao tác để đối chiếu. Khi hủy hợp lệ, dòng được chọn mang số lượng đã hủy, phần còn lại thành dòng tiếp tục phục vụ ở trạng thái cũ. Trong lúc chờ duyệt, số lượng và trạng thái phục vụ giữ nguyên. Món Xong hoặc Đã phục vụ bị lỗi có thể được quản lý duyệt Miễn phí. Nếu món đã giao, giữ dấu vết giao. Món thay thế hoặc làm lại được gửi theo UC05 sau khi nhánh hủy/miễn phí hợp lệ, tạo dòng Chờ mới có liên kết dòng cũ. Lưu UUID, yêu cầu duyệt và kết quả dòng món trong `tac_vu_dong_mon`. Ghi liên kết dòng thay thế trong cùng giao dịch với lượt gửi thay thế.
- **UC08, BR05–BR06.** Khi chuyển bàn, kiểm tra lại đúng order nguồn và bàn đích Trống đủ chỗ tại lúc xác nhận. Gán order sang đích, đích Có khách, nguồn Đang dọn. Bàn chính của một nhóm đã gộp có thể nhận thêm bàn phụ. Khi gộp, từng bàn phụ phải Có khách, có đúng order Đang mở đã chọn và không đứng đầu nhóm khác. Trong một giao dịch, chuyển món sang order chính giữ nguyên trạng thái dòng, cộng số khách, đóng order phụ và đặt bàn phụ ở Đã gộp, trỏ về bàn chính. Nếu một bàn không còn hợp lệ, hủy toàn bộ thao tác. Khi order chính đóng theo UC10/UC19, đưa cả nhóm sang Đang dọn và xóa liên kết bàn chính trên các bàn phụ.
- **UC11.** Phục vụ xác nhận từng bàn đã dọn để chuyển Đang dọn sang Trống, ghi người xác nhận và thời gian. Tiến trình giữ bàn xét lại bàn Trống theo BR03.

### 4.3. Thanh toán, duyệt và chốt ca

- **UC10, UC19, UC20 và BR13.** Chặn ở cả ba thời điểm yêu cầu thanh toán, lập hóa đơn và xác nhận thu nếu có món Chờ, Đang làm hoặc Xong. Trả danh sách các dòng đang chặn. UC10 chuyển bàn chính từ Có khách sang Chờ thanh toán khi order có ít nhất một dòng và đạt BR13, kể cả khi tất cả dòng đã kết thúc mà không tính tiền. Ghi thời điểm yêu cầu và báo thu ngân. Chỉ Đã phục vụ được tính tiền. Nếu danh sách tính tiền đổi trước khi thu, yêu cầu thu ngân đối chiếu lại bản tạm tính mới. Mỗi order có tối đa một hóa đơn hiệu lực gồm Tạm tính hoặc Đã thanh toán.
- **BR08, BR10, UC22, UC24.** Phí phục vụ bằng 5% tiền món Đã phục vụ. VAT bằng 8% của tiền món cộng phí trừ giảm giá. Tổng bằng tiền món cộng phí, trừ giảm, cộng VAT. Áp dụng một khuyến mãi mỗi hóa đơn. Xét ngày, khung giờ, số khách, giá trị đơn tối thiểu, giới hạn chương trình và lượt voucher. Mức giảm tối đa tự áp dụng bằng 10% tiền món trước phí và VAT, kể cả voucher số tiền cố định. Vượt ngưỡng thì chờ quản lý duyệt. Tạm tính giữ tổng hiện hành trong khi chờ, từ chối thì mức giảm bằng 0. Thu ngân có thể rút đề nghị của mình khi còn Chờ duyệt. Kiểm tra lại điều kiện và lượt khuyến mãi khi chốt thanh toán trong cùng giao dịch. Tuần tự hóa sử dụng lượt cuối của mỗi chương trình, tính lượt đã dùng từ hóa đơn Đã thanh toán. Mã hết lượt hoặc hết hiệu lực cần tính lại và đối chiếu tổng mới trước khi thu.
- **UC19, UC23.** Hỗ trợ tiền mặt, chuyển khoản VietQR và kết hợp trên một hóa đơn chung. Với tiền mặt, tính tiền thừa theo khoản khách đưa và lưu tiền mặt thực thu. QR động gắn số tiền chuyển khoản và nội dung của hóa đơn. Hai khoản thực thu phải cộng đúng tổng tiền. Ghi khoản thu, khóa hóa đơn, đóng order và chuyển cả nhóm bàn sang Đang dọn nguyên tử. In từ dữ liệu đã ghi sau khi commit. Phiếu tạm tính, hóa đơn đã thu và bản in lại có nhãn phân biệt. Lỗi in cho phép in lại mà không chạy lại thao tác thu tiền.
- **UC19 (4b).** Khi khách gọi thêm, hủy hóa đơn tạm, đưa bàn chính về Có khách trên cùng order và giữ các bàn phụ Đã gộp.
- **UC10 (3b), UC19 (3a), BR07.** Order chưa từng có dòng món do phục vụ gửi đề nghị đóng từ MH10. Order có dòng nhưng tất cả Đã hủy, Hết món hoặc Miễn phí do thu ngân gửi từ MH30. Khi duyệt, kiểm tra lại đúng nhánh và yêu cầu còn Chờ duyệt. Đóng không thu tiền, hủy hóa đơn tạm nếu có và đưa cả nhóm bàn sang Đang dọn. Lần đóng này không sinh hóa đơn mới, doanh thu hoặc thất thu. Nếu từ chối, giữ order Đang mở và bàn chính giữ Có khách ở nhánh 3b hoặc Chờ thanh toán ở nhánh 3a.
- **UC19 (7c).** Phục vụ hoặc thu ngân gửi đề nghị khi khách bỏ về và còn khoản phải thu. Khi quản lý duyệt, kiểm tra yêu cầu còn Chờ duyệt, order còn Đang mở, bàn chính còn Chờ thanh toán và vẫn có khoản phải thu. Ghi khoản còn phải thu tại lúc duyệt thành thất thu, đóng order sang Bỏ về, hủy hóa đơn tạm nếu có và chuyển cả nhóm bàn sang Đang dọn. Khi từ chối, giữ trạng thái phục vụ và hóa đơn hiện tại.
- **UC25, BR09.** Hóa đơn đã thu được khóa. Thu ngân hoặc quản lý có thể lập đề nghị hủy có lý do theo đặc tả UC25. Chỉ quản lý quyết định khi đề nghị còn Chờ duyệt và hóa đơn còn Đã thanh toán. Duyệt hủy loại hóa đơn khỏi doanh thu hợp lệ và hoàn lượt chương trình/voucher đúng một lần. Từ chối giữ nguyên hóa đơn và lượt đã dùng. Nếu cần, thu ngân mở hoặc tạo duy nhất một chứng từ thay thế trên cùng order, tham chiếu hóa đơn đã hủy và kiểm tra lại mọi khoản thu, điều kiện khuyến mãi trước khi khóa. Việc hủy và thay thế giữ trạng thái order và các bàn.
- **FR20, UC29.** Doanh thu lấy từ hóa đơn Đã thanh toán. Đối soát theo thời gian và thu ngân, đếm hóa đơn kết hợp một lần và cộng hai khoản vào đúng tổng. Biên bản ghi tiền hệ thống, quỹ đầu ca, tiền thực đếm, chênh lệch, giảm giá và các hóa đơn đã thu bị hủy trong ca. Chênh lệch bằng tiền thực đếm trừ quỹ đầu ca và tiền mặt thực thu. Cảnh báo bàn chờ thanh toán còn tồn để xử lý hoặc bàn giao. Khi quản lý xác nhận, tính lại số liệu và lưu biên bản khóa với ảnh chụp số liệu khi chốt. Khóa duy nhất theo thời điểm bắt đầu, kết thúc và thu ngân.
- **FR21.** Lưu MST, tên, địa chỉ doanh nghiệp và email nếu khách yêu cầu hóa đơn điện tử. Chuyển yêu cầu xuất XML/PDF sau khi thu tiền đã commit. Demo dùng dữ liệu giả và hiển thị rõ trạng thái mô phỏng. Tích hợp thiết bị in bếp dự phòng và nhà cung cấp phát hành qua điểm nối riêng để có thể kiểm tra kết quả thực tế.

### 4.4. Cấu hình vận hành

- **UC26.** Quản lý danh mục và món, quy định giá dương, kiểm tra tên trùng trong danh mục. Ngừng bán để giữ dữ liệu tham chiếu khi món vẫn được dùng trong order.
- **UC27.** Quản lý xem, thêm và chỉnh bàn, sức chứa, khu vực và vị trí theo thiết kế. Kiểm tra ảnh hưởng đến phiếu đặt và order trước khi ngừng sử dụng bàn.
- **UC28.** Quản lý tạo, chỉnh, gán một vai trò và khóa tài khoản. Dữ liệu nhân viên đã tham gia nghiệp vụ phải giữ được định danh trên các bản ghi lịch sử.

## 5. Trạng thái và dữ liệu

Giữ mã trạng thái máy theo bảng 3.3. UI dùng nhãn tiếng Việt tương ứng. Từng chuyển trạng thái phải đi qua lệnh nghiệp vụ của mục 4.

| Đối tượng | Giá trị lưu |
| --- | --- |
| Bàn | `TRONG`, `DA_DAT`, `CO_KHACH`, `CHO_THANH_TOAN`, `DANG_DON`, `DA_GOP` |
| Phiếu đặt | `DA_XAC_NHAN`, `DA_CHECK_IN`, `DA_HUY`, `KHONG_DEN` |
| Order | `DANG_MO`, `DA_THANH_TOAN`, `DA_GOP`, `BO_VE`, `DONG_KHONG_THU_TIEN` |
| Dòng món | `CHO`, `DANG_LAM`, `XONG`, `DA_PHUC_VU`, `DA_HUY`, `HET_MON`, `MIEN_PHI` |
| Hóa đơn | `TAM_TINH`, `DA_THANH_TOAN`, `DA_HUY` |
| Yêu cầu duyệt | `CHO_DUYET`, `DA_DUYET`, `TU_CHOI`, `DA_HUY` |

Mô hình mục 3.4 có 19 bảng. Giữ tên nghiệp vụ `snake_case`, khóa và liên kết theo từ điển dữ liệu. Dùng kiểu tương đương PostgreSQL cho các kiểu đã nêu trong báo cáo.

| Nhóm dữ liệu | Bảng |
| --- | --- |
| Nhân viên | `vai_tro`, `nhan_vien` |
| Bàn và đặt bàn | `khu_vuc`, `ban`, `phieu_dat` |
| Thực đơn | `danh_muc`, `mon_an` |
| Order và thao tác món | `orders`, `chi_tiet_order`, `luot_gui_bep`, `tac_vu_dong_mon` |
| Thanh toán | `khuyen_mai`, `voucher`, `hoa_don`, `chi_tiet_hoa_don` |
| Phê duyệt và kiểm toán | `yeu_cau_duyet`, `nhat_ky_kiem_toan` |
| Chốt ca | `bien_ban_chot_ca`, `hoa_don_huy_trong_ca` |

Ràng buộc bắt buộc ở cơ sở dữ liệu gồm một order Đang mở mỗi bàn, một hóa đơn hiệu lực mỗi order, khóa ghép `(ma_order, ma_gui)` và khóa `ma_tac_vu`, các khóa ngoại, trạng thái hợp lệ và số liệu nằm trong miền giá trị. Dùng khóa hàng và kiểm tra lại điều kiện trong giao dịch cho thao tác tranh chấp, gồm giữ/đặt bàn, đổi nhóm bàn, chuyển trạng thái món, duyệt, xác nhận thu và chốt ca. Lưu người, giờ, lý do và đối tượng của thao tác duyệt, từ chối, hủy và các thay đổi cần kiểm toán cùng giao dịch nghiệp vụ.

Tiền đã tính và lưu là VND nguyên. Dùng `BigDecimal` cho phép tính tỷ lệ và `numeric(12,0)` cho cột tiền theo mục 3.4. Quy ước đề xuất là làm tròn `HALF_UP` tới đồng ở từng khoản tiền phát sinh từ tỷ lệ, sau đó tính tổng từ các khoản đã làm tròn. So sánh ngưỡng duyệt với 10% chính xác của tiền món trước phí và VAT. Kiểm tra bằng hai mẫu trong báo cáo, B05 có tổng 1.033.182 đồng sau khi giảm 100.700 đồng, B12 còn 797.040 đồng nếu duyệt giảm 123.000 đồng.

## 6. Hợp đồng API và đồng bộ thiết bị

- REST dưới `/api/v1`. Dùng tài nguyên đọc riêng cho lịch đặt, sơ đồ bàn, order, bếp, hóa đơn, yêu cầu duyệt và ca. Lệnh ghi tách theo nghiệp vụ và truyền ID đối tượng được chọn cùng dữ liệu cần thiết. Chủ thể thao tác lấy từ phiên, thời điểm lấy từ máy chủ. Tổng tiền, vai trò và chuyển trạng thái được máy chủ xác định.
- Dùng phiên phía máy chủ và cookie `HttpOnly`, thiết lập `SameSite` phù hợp cùng origin, bật `Secure` khi chạy HTTPS, và áp dụng CSRF cho yêu cầu thay đổi dữ liệu. Login, logout và thay đổi mật khẩu có hành vi theo UC01–UC03. SSE heartbeat, kết nối lại và tải nền không được coi là thao tác của người dùng để kéo dài phiên.
- Phản hồi lỗi theo `application/problem+json`, có mã ổn định và thông báo nghiệp vụ tiếng Việt ở UI. Dùng `401` khi thiếu phiên hợp lệ, `403` khi ngoài quyền, `409` khi dữ liệu đã thay đổi hoặc mã thao tác có xung đột, `422` khi dữ liệu nhập không đáp ứng điều kiện kiểm tra. Phản hồi BR13 nêu các dòng chặn. Hóa đơn đổi trước khi thu trả dữ liệu cần đối chiếu lại.
- SSE tại `/api/v1/events` báo đối tượng thay đổi và ID cần tải lại, theo quyền và phạm vi màn hình. Chỉ phát sau commit. Khi mở hoặc nối lại luồng, tải trạng thái hiện hành và xử lý các thông báo đến trong lúc tải. Khi SSE chưa hoạt động, màn hình báo trạng thái kết nối và thử tải lại cho đến khi kết nối ổn định. Màn hình bếp hiển thị lần cập nhật cuối và đợi tải trạng thái mới trước khi nhận thao tác trong thời gian mất kết nối.
- IndexedDB giữ riêng bản nháp và lệnh đã xác nhận của UC05/UC06/UC13 theo tài khoản và order. Lưu UUID cùng payload trước lần gửi đầu. Khi mất phản hồi hoặc kết nối, gửi lại đúng UUID và nội dung sau khi phiên của cùng tài khoản hoạt động lại. Chỉ xóa lệnh đã được xử lý sau khi nhận và hiển thị kết quả. Với lệnh bị từ chối, hiển thị lý do và cho người dùng sửa hoặc bỏ lượt. Báo nếu lưu cục bộ thất bại trước khi xác nhận gửi. Máy chủ ghi kết quả và thay đổi nghiệp vụ cùng giao dịch, để gửi lại đồng thời chỉ thực thi một lần.
- Khi MH20 mất kết nối mà máy chủ còn đường truyền đến máy in bếp, phục vụ yêu cầu in dự phòng từ lượt đã ghi, chứa số bàn, mã gửi và dòng món đã nhận. Bếp đối chiếu các dòng trên phiếu với danh sách đang lưu khi MH20 hoạt động trở lại.

## 7. Tiêu chí nghiệm thu

| Mã | Mục tiêu và cách kiểm tra |
| --- | --- |
| NFR01 | Đo từ khi thao tác ghi thành công đến lúc màn hình nhận hiển thị. Ít nhất 95% lượt cập nhật trong 3 giây trên LAN. |
| NFR02 | Đo tạm tính trong 2 giây và hoàn tất in K80 trong 3 giây. Ghi riêng kết quả thử trên máy in thật. |
| NFR03 | Kiểm tra ít nhất 30 bàn hoạt động, 178 khách và 20 thiết bị đồng thời. Ghi cấu hình máy, kịch bản tải và CPU máy chủ, với mục tiêu dưới 70%. |
| NFR04 | Theo dõi các lần gián đoạn trong giờ mở cửa 10:00–22:30. Mục tiêu sẵn sàng từ 99,5% và gián đoạn dưới 2 giờ/tháng. |
| NFR05 | Ngắt kết nối hoặc làm mất phản hồi sau khi commit. Kiểm tra tự đồng bộ trong 5 giây sau khi có mạng, không trùng dòng, kể cả gửi đồng thời hoặc lượt toàn món hết. Đối chiếu quy trình phiếu bếp dự phòng. |
| NFR06 | Dùng PostgreSQL thật để kiểm tra tính nguyên tử khi chuyển/gộp, tranh chấp hóa đơn và voucher. Xác nhận sai số tiền 0 đồng và tối đa một hóa đơn hiệu lực mỗi order. |
| NFR07 | Kiểm tra phân quyền từ API, khóa tạm 15 phút sau 5 lần sai liên tiếp, hết phiên sau 30 phút không thao tác, và nhật ký đủ người, giờ, đối tượng, lý do với thời hạn lưu tối thiểu 12 tháng. |
| NFR08 | Kiểm tra tablet 8–11 inch, màn hình bếp và máy quầy. Nút chạm tối thiểu 44×44 px, trạng thái bàn có màu và chữ, mục tiêu nhân viên mới gọi món và thanh toán sau tối đa 30 phút hướng dẫn. |
| NFR09 | Lập bản sao toàn bộ 23:00 và lưu WAL trên thiết bị độc lập cách nhau tối đa 15 phút. Diễn tập phục hồi đến một thời điểm, kiểm tra dữ liệu, đo RPO ≤ 15 phút và RTO ≤ 30 phút. |

Các ca chấp nhận theo luồng gồm check-in tách với mở bàn, tranh chấp hai phiếu đặt, hủy một phần trước và sau duyệt, bếp cập nhật món đồng thời với quản lý duyệt, chuyển/gộp khi một bàn thay đổi, chặn thu khi còn món Xong chưa giao, hai nhánh đóng không thu, khách bỏ về, thanh toán kết hợp, in lại, hủy hóa đơn và hoàn voucher đúng một lần, chứng từ thay thế và khóa chốt ca. Mỗi kết quả kiểm thử ghi dữ liệu đầu vào, trạng thái trước/sau và mã UC/BR/NFR liên quan. Các chỉ tiêu vận hành, thiết bị và tải cần bằng chứng đo tương ứng để ghi nhận đạt.

## 8. Thứ tự triển khai

1. **Nền và luồng xuyên suốt.** Dựng hai phần ứng dụng, PostgreSQL, Flyway, phiên và phân quyền. Nạp dữ liệu giả. Hoàn thành mở bàn → gọi món → bếp chế biến → giao món → thu tiền → dọn bàn. Chạy luồng qua các vai trò và thử gửi lại UC05.
2. **Đặt bàn và vận hành món.** Hoàn thành lịch đặt, check-in, giữ bàn/không đến, chuyển/gộp, báo hết/mở lại, hủy một phần, đổi món và miễn phí có duyệt.
3. **Thanh toán và quản lý.** Hoàn thành khuyến mãi, voucher, VietQR, K80, ngoại lệ thanh toán, chứng từ thay thế, chốt ca, thống kê và quản trị danh mục/bàn/nhân viên.
4. **Nghiệm thu.** Diễn một ca hoàn chỉnh bằng dữ liệu giả, chạy các ca đồng thời, mất mạng và khôi phục. Ghi kết quả thử thiết bị, tải và các giới hạn mô phỏng vào phần demo.
