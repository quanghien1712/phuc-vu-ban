# Quy tắc làm việc trong `phuc-vu-ban`

## Nguồn và phạm vi

- Xây mới trong thư mục này. Đọc [SPEC.md](SPEC.md) và đối chiếu chương 1–3 của [PTTKv2.pdf](PTTKv2.pdf) trước khi thực hiện phần liên quan. Giữ báo cáo gốc để truy vết. Các ca trong chương 4 chỉ được dùng sau khi đối chiếu BR và UC hiện hành.
- Dùng đúng mã FR, NFR, BR, UC và MH khi liên kết yêu cầu, ca kiểm thử và ghi chú triển khai. Nếu hai chỗ trong báo cáo mâu thuẫn và kết quả nghiệp vụ có thể khác nhau, ghi vị trí, phương án và ảnh hưởng để chốt. Tiếp tục phần độc lập trong khi chờ quyết định.
- Giữ stack đã chốt gồm Java 21, Spring Boot, Spring Security, React, TypeScript, Vite, PostgreSQL 17, Flyway, SSE, IndexedDB và Docker Compose. Chốt phiên bản phụ thuộc khi tạo dự án và lưu lockfile cùng Maven Wrapper.

## Ranh giới mã nguồn

- Giữ một backend Spring Boot chia theo mô-đun nghiệp vụ trong `backend/` và một frontend trong `frontend/`. Viết thay đổi theo luồng chạy từ màn hình đến API và PostgreSQL.
- Dùng controller và DTO cho hợp đồng HTTP. Đặt quyền và quy tắc chuyển trạng thái trong lớp xử lý nghiệp vụ của máy chủ. Repository chịu trách nhiệm truy vấn và khóa. React hiển thị kết quả và gửi lệnh theo hợp đồng API.
- Dùng các hình ở mục 3.5 làm chuẩn về chức năng, nhóm thông tin và bố cục chính. Có thể cải tiến trình bày, điều hướng và bố cục responsive. Kiểm tra đủ thao tác, thông tin, quyền và phản hồi nghiệp vụ cho từng màn hình theo đặc tả. Ưu tiên tablet phục vụ, màn hình bếp và máy quầy. Dùng tiếng Việt có dấu, màu trạng thái đi cùng chữ và vùng chạm tối thiểu 44×44 px.
- Giữ mã trạng thái máy theo bảng 3.3 và API dưới `/api/v1`. Khi kiểm tra một màn hình, đối chiếu theo mã UC/MH và thao tác người dùng thực hiện được. Dùng ảnh bản chạy để cập nhật hình trong báo cáo khi đến lượt hoàn thiện báo cáo.
- Lưu bí mật, tài khoản demo, cấu hình VietQR và dữ liệu theo môi trường ngoài mã nguồn. Tệp cấu hình mẫu dùng giá trị giả. Dùng dữ liệu giả cho seed, kiểm thử, ảnh chụp và demo.

## Dữ liệu, giao dịch và phiên

- Dùng Flyway cho mọi thay đổi lược đồ và dữ liệu chuẩn. Giữ migration đã áp dụng, tạo migration mới cho lần sửa sau. Bật kiểm tra ánh xạ Hibernate, tránh tự sửa lược đồ qua ORM. Giữ khóa ngoại, ràng buộc miền và chỉ mục duy nhất có điều kiện từ mục 3.4.
- Dùng số nguyên VND cho khoản tiền đã chốt, `BigDecimal` khi tính tỷ lệ. Tính và kiểm tra lại tổng tiền trên máy chủ. Diễn giải thanh toán kết hợp là hai khoản thực thu trên một hóa đơn chung. Kiểm tra BR13 ở lúc yêu cầu thanh toán, lập hóa đơn và xác nhận thu.
- Kiểm tra quyền, đối tượng và trạng thái hiện tại trước khi ghi. Với thao tác có tranh chấp, khóa các bản ghi liên quan theo thứ tự nhất quán và kiểm tra lại trong cùng giao dịch. Ghi nhật ký với thay đổi nghiệp vụ, dùng mã nhân viên từ phiên và giờ của máy chủ. Chỉ phát SSE và gửi lệnh in sau commit.
- Lệnh gửi lại phải giữ UUID, người gửi và payload. Tra kết quả đã ghi trước khi áp dụng điều kiện của lệnh mới. Lưu kết quả một lần trong giao dịch với thay đổi nghiệp vụ. Giao diện giữ bản nháp và lượt đã xác nhận ở IndexedDB theo tài khoản. Khi nối lại SSE, tải trạng thái hiện hành từ API.
- Dùng phiên phía máy chủ, bcrypt và CSRF. Phân biệt khóa tạm với khóa do quản lý. Dùng `Asia/Ho_Chi_Minh` cho mốc nghiệp vụ, dùng đồng hồ có thể cố định trong test cho các ca biên về giờ hẹn, khóa và hết phiên.

## Xác minh thay đổi

- Với thay đổi nghiệp vụ, chạy ca liên quan và kiểm tra cả kết quả hiển thị lẫn dữ liệu sau giao dịch. Nếu thay đổi tác động tới nghiệp vụ nhiều vai trò, kiểm tra các màn hình đó qua phiên riêng.
- Kiểm thử migration, chỉ mục, khóa và tranh chấp trên PostgreSQL bằng Testcontainers. Bổ sung ca kiểm thử khi hành vi mới hoặc hồi quy quan trọng chưa được bao phủ. Ưu tiên ca sai quyền, thao tác lặp, dữ liệu đổi giữa lúc xem và xác nhận, hoặc mất phản hồi sau commit khi liên quan.
- Kiểm tra build, kiểm tra kiểu TypeScript và test liên quan trước khi bàn giao. Cập nhật đặc tả và mã truy vết khi thay đổi một hành vi đã chốt. Ghi rõ bước chưa xác minh và phân biệt kết quả thử từ dữ liệu demo với kết quả đo trên thiết bị, tải và môi trường nghiệm thu.
