# Sen Việt · Hệ thống quản lý phục vụ bàn

Ứng dụng tổ chức các màn hình theo năm vai trò và bố cục chính của mục 3.5. Xem bảng đối chiếu màn hình, chức năng và các điều kiện nghiệm thu trong [SPEC.md](SPEC.md).

## Chạy demo trên Windows

Máy chạy demo cần **Docker Engine đang chạy** và **Docker Compose**. Docker Desktop là tùy chọn. Docker Engine và Compose đã cài riêng cũng chạy được, miễn là Docker được cấu hình để chạy container Linux.

Mở PowerShell và kiểm tra môi trường Docker.

```powershell
docker info
docker compose version
```

- Nếu `docker info` báo không kết nối được, khởi động Docker Engine rồi kiểm tra lại.
- Nếu `docker compose version` báo không nhận lệnh `compose`, cài thêm Docker Compose rồi kiểm tra lại.

Khi cả hai lệnh đều chạy được, mở PowerShell tại thư mục dự án rồi thực hiện các bước sau. Lệnh đầu tạo `.env` từ cấu hình mẫu trong lần đầu.

```powershell
if (-not (Test-Path -LiteralPath '.env')) { Copy-Item -LiteralPath '.env.example' -Destination '.env' }
docker compose up -d --build
docker compose logs -f app
```

Sau khi ứng dụng khởi động, mở [Sen Việt](http://localhost:8080/). Đăng nhập bằng mật khẩu `DEMO_PASSWORD` trong `.env`. Dữ liệu mẫu được nạp vào cơ sở dữ liệu trống khi bật `DEMO_ENABLED`. Có 30 bàn và 16 món. Nếu cần truy cập từ tablet trong LAN, cấu hình `APP_BIND` và cổng phù hợp trong `.env`.

| Tài khoản | Vai trò và thao tác trong mốc này |
| --- | --- |
| `letan` | Lịch đặt theo bàn và giờ, lập/sửa/hủy phiếu, check-in, sơ đồ bàn |
| `phucvu` | Mở bàn, gọi/giao món, chuyển/gộp bàn, đổi/hủy món, yêu cầu thanh toán, in phiếu bếp dự phòng và báo đã dọn |
| `bep` | Bảng bếp, lịch sử, bắt đầu/hoàn tất, báo hết hoặc mở lại, báo thiếu nguyên liệu cho quản lý |
| `thungan` | Tạm tính, khuyến mãi, tiền mặt/VietQR/kết hợp, lịch sử, phiếu in K80, đề nghị hủy, chứng từ thay thế và gửi đối soát |
| `quanly` | Duyệt món và ngoại lệ thanh toán, thực đơn, sơ đồ và vị trí bàn, nhân viên, doanh thu, chốt ca |

## Xem dữ liệu theo tình huống

Dùng [bảng tình huống demo](demo/CASEBOOK.md) để mở đúng vai trò, bàn và hóa đơn. Bộ dữ liệu có đủ sáu trạng thái bàn, bảy trạng thái món, ba hình thức thanh toán, các hàng chờ duyệt và hai trạng thái chốt ca. Bảng cũng có hướng dẫn nạp vào một bản demo khác và cách thử các tình huống cần hai phiên hoặc thiết bị thật.

## Diễn thử một lượt phục vụ

1. Mở ba hồ sơ trình duyệt riêng cho `phucvu`, `bep` và `thungan`. Các tab cùng hồ sơ chia sẻ một phiên đăng nhập.
2. Phục vụ chọn bàn trống B01, mở cho hai khách, chọn hai phần salad ức gà rồi bấm **Gửi bếp**.
3. Bếp lọc B01, chọn **Bắt đầu làm** rồi **Hoàn tất**. Phục vụ mở tab **Đã gửi**, xác nhận **Đã giao**, rồi **Yêu cầu thanh toán**.
4. Thu ngân chọn B01. Tạm tính cho hai phần salad là 170.100 đồng. Nhập 200.000 đồng, xác nhận thu và đối chiếu tiền thừa 29.900 đồng. Nút in mở mẫu hóa đơn cho khổ K80. Khi in trên máy thật, chọn khổ giấy 80 mm và tùy chỉnh đầu/chân trang trong hộp thoại in.
5. Phục vụ về sơ đồ bàn, chọn B01 và **Báo đã dọn**. Bàn trở lại Trống.

Để thử các màn hình bổ sung, đăng nhập `letan` và đặt một bàn trong 30 phút tới, sau đó check-in để bàn có thể mở từ tài khoản phục vụ. Bàn B02 trong dữ liệu mẫu đã chờ thanh toán. Nhập mã `KM15`, dùng tài khoản `quanly` duyệt, rồi thử thanh toán **Kết hợp**. Cuối ca, thu ngân nhập quỹ và tiền đếm, xem đối soát rồi gửi sang quản lý. Quản lý chọn biên bản đang chờ để xác nhận.

Khi để trống `VIETQR_BIN` và `VIETQR_ACCOUNT`, bản chạy hiển thị QR mô phỏng cùng số tiền và nội dung. Khi cấu hình tài khoản thụ hưởng, ảnh chuyển khoản dùng Quick Link và cần kết nối Internet. Thu ngân xác nhận khoản chuyển theo sao kê. Hóa đơn điện tử trong demo lưu thông tin doanh nghiệp, cho tải XML và in PDF qua trình duyệt. [Tài liệu Quick Link VietQR](https://www.vietqr.io/qr-dong)

## Kiểm tra khi phát triển

Frontend dùng `npm ci` sau đó `npm run build` từ `frontend/`. Có thể chạy `npm run dev` khi máy chủ API nghe ở cổng 8080.

Backend dùng Java 21 và Maven Wrapper. Bộ test cần Docker Engine đang chạy để tạo PostgreSQL 17 riêng. Từ `backend/`, chạy lệnh sau.

```powershell
.\mvnw.cmd test
```

Bộ test kiểm tra phiên, CSRF, khóa đăng nhập, đặt/check-in, chuyển/gộp, chống trùng lượt gọi, hủy một phần, báo hết, duyệt giảm giá, BR13, tranh chấp thu tiền, thanh toán kết hợp, hủy/thay thế và bàn giao chốt ca. Việc in K80 trên thiết bị, phát hành hóa đơn điện tử thật, đo tải LAN và diễn tập sao lưu thuộc nghiệm thu tích hợp.
