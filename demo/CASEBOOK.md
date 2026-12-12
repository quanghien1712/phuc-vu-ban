# Xem các tình huống demo Sen Việt

Mở [bản demo đang chạy](http://localhost:18080/) và đăng nhập bằng tài khoản của vai trò cần xem. Mật khẩu mẫu là giá trị `DEMO_PASSWORD` trong `.env.example`. Tải lại trang nếu đã mở trước khi nạp dữ liệu. Dùng hồ sơ trình duyệt riêng nếu cần xem hai vai trò cùng lúc.

Các mã bàn và hóa đơn dưới đây là của bản demo đang chạy. Trong môi trường khác, lệnh nạp sẽ in bảng mã thực tế. Tình huống thay đổi theo thao tác bạn thực hiện. Phiếu hẹn và khóa tạm cũng chuyển trạng thái theo giờ máy chủ.

| Tài khoản và màn hình | Mẫu để mở | Kiểm tra khi xem |
| --- | --- | --- |
| `letan` · Lịch đặt bàn, MH01–MH02 · UC15–UC18 | Tìm **Demo** vào ngày nạp. B08 giữ cho An, B10 đã check-in cho Bình, B13 có phiếu đã hủy, B14 có phiếu không đến. Hà có lịch 19:00 và Linh có lịch ngày kế tiếp. | Chọn từng phiếu để xem khách, số người, giờ và ghi chú. Sửa/hủy phiếu còn hiệu lực, kiểm tra bàn đủ chỗ, trùng lịch và thời gian check-in. Phiếu B08 tự chuyển Không đến nếu quá 15 phút sau giờ hẹn. |
| `phucvu` · Sơ đồ, MH10 · UC04, UC09–UC11 | **Tất cả** hiển thị đủ sáu trạng thái. B01 trống, B10 khách đã đến, B04 đã gộp vào B03, VIP01 đang dọn. | Thử mở B01 hoặc mở theo phiếu ở B10. Chọn VIP01 để báo đã dọn. |
| `phucvu` · Chuyển/gộp, MH41–MH42 · UC08 | B03 là bàn chính, B04 là bàn phụ, B23 có order đang mở. | Mở chuyển bàn từ B23 để xem bàn trống và bàn bị khóa lựa chọn. Mở gộp từ B03 và chọn B23 để diễn thử thêm bàn vào nhóm. |
| `phucvu` · Order, MH11/MH21 · UC05–UC06, UC09–UC10, BR13 | B07 có order rỗng. B20 có đủ bảy trạng thái món, gồm một món hủy một phần và một món thay cho dòng đã hết. B18/B19 có yêu cầu hủy/miễn phí đang chờ. | B20 → **Xem món chờ giao** → **Đã gửi**. Xem lý do hủy/đổi, in phiếu bếp dự phòng, thử yêu cầu thanh toán khi còn món chưa giao. B07 có thể gọi lượt mới hoặc đề nghị đóng order rỗng. |
| `bep` · Danh sách bếp, MH20 · UC12–UC14 | Lọc B20 để thấy ba cột Chờ, Đang làm, Xong. **Lịch sử xử lý** có món bị hủy và món hết. Trà nhài Demo (MN90) đang báo hết. | Thử bắt đầu, hoàn tất, báo thiếu nguyên liệu và mở bán lại MN90. Xem phục vụ nhận trạng thái mới ở phiên khác. |
| `thungan` · Thanh toán, MH30–MH32 · UC19–UC20, UC22–UC23, FR21 | B13 tiền mặt, B14 VietQR, B15 kết hợp, B16 đang chờ duyệt giảm giá, B24 thử ưu đãi. | Chọn hình thức tương ứng. Kiểm tra tổng, tiền thừa, QR, hai khoản kết hợp, form thông tin doanh nghiệp và mẫu in trước khi xác nhận. Nếu khách gọi thêm, chọn **Quay lại phục vụ**. |
| `thungan` · Ngoại lệ thanh toán, MH30 · UC19 | B25 chỉ có món Hết món/Miễn phí. B26 còn khoản phải thu. | Gửi đề nghị đóng không thu tiền từ B25 hoặc khách bỏ về từ B26. B11/B12/B17 đã có sẵn yêu cầu để quản lý mở xem. |
| `thungan` hoặc `quanly` · Lịch sử, MH30–MH32 · UC23, UC25, FR21 | Hóa đơn 3 tiền mặt, 4 VietQR, 5 kết hợp có thông tin doanh nghiệp, 6 đã xin hủy, 7 đã hủy và có thể lập chứng từ thay thế, 8 đã có chứng từ thay thế số 9. | Xem số tiền, in lại và liên kết hóa đơn gốc. Thu ngân có thể thử lập chứng từ thay thế từ hóa đơn 7. |
| `quanly` · Duyệt yêu cầu món, MH22 · UC06–UC07 | B18 xin hủy 1 trong 3 phần đang làm. B19 xin miễn phí 1 trong 2 phần đã giao. B20 có quyết định mẫu. | Chọn **Tất cả** để xem cả yêu cầu đã xử lý. Mở chi tiết xem số lượng gốc, số lượng đề xuất và lý do, sau đó thử duyệt hoặc từ chối. |
| `quanly` · Duyệt thanh toán, MH33 · UC10, UC19, UC24–UC25 | B11 đóng order rỗng, B12 đóng order đã hủy hết món, B16 giảm giá 15%, B17 khách bỏ về, hóa đơn 6 chờ hủy. | Xem tác động và lý do trước khi quyết định. Chọn **Tất cả** để xem yêu cầu đã duyệt, bị từ chối và đã rút. |
| `thungan` hoặc `quanly` · Đối soát, MH34 · FR20 | Biên bản 1 đã chốt, khớp két. Biên bản 2 chờ chốt, thiếu 2.000 đồng. | Xem tiền mặt, chuyển khoản, giảm giá, hóa đơn hủy và chênh lệch. Chạy đối soát để xem cảnh báo bàn tồn, rồi thử chốt ở phiên quản lý. |
| `quanly` · Quản lý, MH03–MH06 · UC26–UC29 | **Đồ uống và bia** có Trà nhài Demo (hết), **Tráng miệng** có Bánh gạo Demo (ngừng bán). **Nhân viên** có tài khoản hoạt động và `demo_khoa_quan_ly` đã khóa. **Thống kê doanh thu** có hóa đơn rải qua ba ngày. | Xem danh mục, bàn theo khu vực, vai trò/khóa và tiền mặt/chuyển khoản theo ngày. Chọn khoảng ngày gồm ngày nạp và hai ngày trước để thấy đủ dữ liệu lịch sử. |
| Các vai trò · Đăng nhập/tài khoản, MH40 · UC01–UC03, BR14 | Năm tài khoản mẫu, tài khoản bị quản lý khóa và `demo_khoa_tam` trong 15 phút sau khi nạp. | Dùng tài khoản phụ mới để thử sai mật khẩu, khóa tạm, đổi mật khẩu, đăng xuất có bản nháp và hết phiên do không thao tác. |

### Mã ưu đãi để thử ở B24

| Mã | Kết quả dự kiến khi bắt đầu demo |
| --- | --- |
| `KM10`, `SEN10` | Nhóm từ bốn khách được giảm 10%. `SEN10` là voucher một lượt. Thử `KM10` ở B13 để thấy phản hồi thiếu số khách. |
| `KM15` | Gửi quản lý vì mức 15% vượt ngưỡng tự áp dụng. |
| `DEMO_DADUNG` | Từ chối vì voucher đã dùng trên hóa đơn số 4. |
| `DEMO_HOAN` | Voucher có thể dùng lại sau khi hóa đơn số 7 bị hủy. |
| `DEMO_HETHAN` | Từ chối vì chương trình đã hết hạn. |

### Ca cần thực hiện trong lúc chạy

| Ca | Cách kiểm tra |
| --- | --- |
| Tranh chấp đặt bàn, chuyển/gộp hoặc thu tiền · BR05–BR06, BR09, BR12, NFR06 | Mở cùng đối tượng ở hai phiên. Thay đổi trạng thái ở phiên thứ nhất rồi xác nhận ở phiên thứ hai. Đối chiếu trạng thái, order và hóa đơn sau giao dịch. |
| Gửi lại sau mất mạng hoặc mất phản hồi · BR11, NFR05 | Thực hiện gửi món hoặc xử lý món khi kết nối bị gián đoạn rồi kết nối lại. Kiểm tra trạng thái đồng bộ, mã lượt và số dòng. Phiếu bếp dự phòng của B20 có sẵn để đối chiếu. |
| Quyền, khóa và hết phiên · BR14, NFR07 | Kiểm tra phản hồi sai vai trò, thứ tự năm lần sai, mốc 15 phút khóa và 30 phút không thao tác. Dùng tài khoản phụ để vẫn đăng nhập được bằng năm tài khoản chính. |
| Thiết bị và vận hành · NFR01–NFR04, NFR08–NFR09, FR21 | Đo trên LAN, tablet, màn hình bếp, máy in K80 và máy chủ nghiệm thu. Thử sao lưu/khôi phục và tích hợp phát hành hóa đơn theo môi trường tương ứng. |

### Nạp trên một bản demo khác

Chạy sau khi ứng dụng đã khởi động và tạo năm tài khoản mẫu. Bộ ca cần 20 bàn trống, gồm các bàn đủ sức chứa cho từng tình huống. Dùng tên dự án Docker Compose và tệp cấu hình của bản demo đó. Ví dụ từ thư mục gốc với dự án Compose mặc định `phuc-vu-ban` và `.env` có `DEMO_ENABLED=true`.

```powershell
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\demo\seed-mockup.ps1 -Project phuc-vu-ban -EnvFile .env
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File .\demo\seed-mockup.ps1 -Project phuc-vu-ban -EnvFile .env -VerifyOnly
```

Lệnh nạp lại sẽ in bảng đối chiếu đã lưu. Chạy xác minh ngay sau khi nạp, khi các ca vẫn ở trạng thái ban đầu.
