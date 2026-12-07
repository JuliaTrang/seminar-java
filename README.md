# Canteen Order

Web đặt món căn tin của Nhóm 5, minh họa cho seminar Java Servlet. Backend dùng Jakarta Servlet 6.0, JDBC (HikariCP) và PostgreSQL, không dùng Spring hay JSP. Frontend là HTML, CSS và JavaScript gọi 13 REST API bằng `fetch`.

Để chạy cả ứng dụng, làm lần lượt: [tạo cơ sở dữ liệu](#tạo-cơ-sở-dữ-liệu) → [cấu hình kết nối](#cấu-hình-kết-nối-postgresql) → [build và chạy](#build-và-chạy-trên-windows) → [kiểm thử](#kiểm-thử).

## Wireframe và API contract

- [Wireframe tương tác](wireframe/index.html) đi qua sáu màn hình gồm thực đơn, chi tiết món, đăng ký, đăng nhập, giỏ hàng và đơn của tôi. Mở `wireframe/index.html` bằng trình duyệt để chạy với dữ liệu mô phỏng. Tài khoản mẫu `minh@example.com` hoặc `trang@example.com` dùng mật khẩu `canteen-demo`.
- [API contract MVP](docs/api-contract.md) mô tả 13 thao tác, JSON request/response, mã lỗi và ánh xạ giữa màn hình với endpoint. [OpenAPI 3.1](docs/openapi.yaml) có thể dùng để import vào Postman.

## Tạo cơ sở dữ liệu

Chạy lần lượt [`database/01_schema.sql`](database/01_schema.sql) rồi [`database/02_seed.sql`](database/02_seed.sql) trong **SQL Editor** của Supabase hoặc bằng `psql` với PostgreSQL 16 trên máy.

- `01_schema.sql` bắt đầu bằng `DROP TABLE`, nên chạy lại sẽ xóa sạch dữ liệu cũ. Supabase hỏi xác nhận trước khi chạy lệnh này.
- Trên Supabase, thêm dòng `SET search_path TO public, extensions;` ở đầu `02_seed.sql` khi chạy trong SQL Editor để tìm thấy hàm `crypt()` của pgcrypto.
- Seed tạo 14 món, trong đó Hủ tiếu Nam Vang có `stock = 0` để thử trường hợp hết món. Hai tài khoản mẫu `minh@example.com` và `trang@example.com` dùng mật khẩu `canteen-demo`. Tài khoản Minh có sẵn một đơn đã hủy.

Chạy lại hai file này trước mỗi buổi demo. Các bộ test và Postman hủy mọi đơn chúng tạo nên `stock` không đổi, nhưng các đơn đã hủy vẫn còn trong trang "Đơn của tôi".

## Cấu hình kết nối PostgreSQL

Trước lần build đầu tiên, mở PowerShell ở thư mục repo. Nếu chưa có `src/main/resources/db.properties`, tạo file từ mẫu:

```powershell
Copy-Item -LiteralPath '.\src\main\resources\db.properties.example' -Destination '.\src\main\resources\db.properties'
```

Trong file vừa tạo, điền `jdbcUrl`, `username` và `password` của database. Với Supabase, lấy thông tin **Session pooler** trong mục **Connect**. Giữ file chứa mật khẩu trên máy cá nhân. Maven đóng gói file này vào `WEB-INF/classes/db.properties` trong WAR, nên mỗi khi đổi cấu hình, hãy build và triển khai lại WAR.

Khi ứng dụng khởi động, kiểm tra log Tomcat. Dòng `HikariCP connection pool started` xác nhận ứng dụng đã khởi tạo pool kết nối. Nếu thấy `Database configuration missing at /WEB-INF/classes/db.properties. Skipping HikariCP startup.`, kiểm tra lại tên và vị trí file trước khi build.

## Build và chạy trên Windows

Cần JDK 17 và bản **Core ZIP** của Apache Tomcat 10.1. Maven Wrapper tải Maven ở lần chạy đầu. [Tải Tomcat 10.1](https://tomcat.apache.org/download-10.cgi)

Mở PowerShell ở thư mục repo. Thay hai đường dẫn mẫu bằng thư mục JDK và Tomcat trên máy.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
$env:CATALINA_HOME = 'C:\tools\apache-tomcat-10.1.62'
.\mvnw.cmd --version
.\mvnw.cmd clean package
```

Kiểm tra lệnh đầu báo `Java version: 17...` và lệnh build báo `BUILD SUCCESS`. WAR được tạo ở `target/canteen.war`. Chép WAR vào `webapps` của Tomcat và chạy server.

```powershell
Copy-Item -LiteralPath '.\target\canteen.war' -Destination (Join-Path $env:CATALINA_HOME 'webapps')
& (Join-Path $env:CATALINA_HOME 'bin\catalina.bat') run
```

Mở [http://localhost:8080/canteen/hello](http://localhost:8080/canteen/hello). Kết quả mong đợi là HTTP `200 OK` với nội dung `Hello Servlet!`. Đổi cổng trong URL nếu cấu hình Tomcat dùng cổng khác.

Mở [http://localhost:8080/canteen/](http://localhost:8080/canteen/) để vào trang thực đơn. Đăng nhập bằng một trong hai tài khoản mẫu để thêm món vào giỏ, đặt đơn và hủy đơn. Ứng dụng có 5 trang:

| Trang | Đường dẫn | Cần đăng nhập |
| --- | --- | --- |
| Thực đơn, lọc theo danh mục và tìm món | `index.html` | Không |
| Chi tiết món | `dish.html?id=<mã món>` | Không, trừ khi thêm vào giỏ |
| Đăng nhập, đăng ký | `auth.html` | Không |
| Giỏ hàng, đặt đơn | `cart.html` | Có |
| Đơn của tôi, hủy đơn | `orders.html` | Có |

Log của ứng dụng nằm trong `logs/localhost.<ngày>.log` của Tomcat, không hiện trong cửa sổ `catalina.bat run`. Lúc khởi động có `HikariCP connection pool started` và `HelloServlet initialized`. Sau đó `LoggingFilter` ghi một dòng cho mỗi request, ví dụ `PUT /canteen/api/orders/5/cancel -> 200 (432 ms)`, và `SessionCounterListener` ghi `Active HTTP sessions = <số>` khi session được tạo hoặc hủy. Nhấn Ctrl+C trong cửa sổ chạy Tomcat để dừng server.

Trên macOS hoặc Linux, dùng `./mvnw clean package` và chạy `"$CATALINA_HOME/bin/catalina.sh" run` sau khi chép WAR vào `$CATALINA_HOME/webapps`.

## Demo lifecycle và forward (SM7)

1. Khởi động Tomcat và tìm `HelloServlet initialized` trong log. Với `loadOnStartup = 1`, servlet được khởi tạo trước request đầu tiên.
2. Mở `/canteen/hello` để xem lời chào. Mở tiếp `/canteen/hello/missing`. Trình duyệt hiển thị trang “404 · Không tìm thấy trang” và giữ URL vừa nhập. Trong thẻ Network, request trả HTTP 404. Servlet dùng `RequestDispatcher.forward` để Tomcat đọc trang HTML trong `WEB-INF/errors` ngay trong request này.
3. Khi Tomcat đang chạy, dùng `python tests/hello_forward.py` để kiểm tra lời chào, trang lỗi và việc chặn truy cập trực tiếp vào file trong `WEB-INF`. Có thể truyền URL gốc của ứng dụng nếu dùng cổng hoặc context khác.
4. Dừng Tomcat và tìm `HelloServlet destroyed` trong log.

## Kiểm thử

Các script trong `tests/` chỉ dùng thư viện chuẩn của Python 3, chạy khi Tomcat đang chạy WAR và CSDL vừa nạp seed. Mặc định script gọi `http://localhost:8080/canteen`. Nếu dùng cổng hoặc context khác, đặt biến `CANTEEN_BASE_URL` (riêng `hello_forward.py` nhận URL làm tham số).

```powershell
python tests/hello_forward.py
python tests/dish_flow.py
python tests/cart_flow.py
python tests/order_flow.py
python tests/order_place_flow.py
npx newman run docs/postman/canteen-order.postman_collection.json
```

| Script | Nội dung kiểm tra | Kết quả trên `main` ngày 07/12/2026 |
| --- | --- | --- |
| `hello_forward.py` | Lời chào, forward sang trang 404 chung, chặn truy cập `WEB-INF`, API chưa đăng nhập trả `401` | 6/6 |
| `dish_flow.py` | Danh sách món, lọc và tìm, chi tiết món, chỉ cho phép `GET` | 4/4 |
| `cart_flow.py` | Thêm, đổi, xóa món; thay đổi bị từ chối không làm hỏng giỏ; mỗi session một giỏ riêng | 4/4 |
| `order_flow.py` | Đơn của tôi, thứ tự lỗi khi hủy `404` → `403` → `409` | 5/5 |
| `order_place_flow.py` | Đặt đơn trừ `stock`, không đủ phần thì `409` và giỏ giữ nguyên, bấm đặt nhiều lần cùng lúc chỉ tạo 1 đơn | 6/6 |
| [Postman collection](docs/postman/README.md) | 52 request cho cả 13 thao tác, chạy bằng Newman | 52/52 request, 192/192 assertion |

Mọi đơn mà test tạo ra đều bị hủy trước khi test kết thúc, nên `stock` trở về như seed. Newman tạo thêm một tài khoản `postman.<thời gian>@example.com` mỗi lần chạy.

## Lỗi thường gặp

| Hiện tượng | Nguyên nhân | Cách xử lý |
| --- | --- | --- |
| `catalina.bat` báo `Neither the JAVA_HOME nor the JRE_HOME environment variable is defined` | Chưa đặt `JAVA_HOME` trong cửa sổ đang chạy | Đặt `$env:JAVA_HOME` như ở phần build, rồi chạy lại |
| Log có `Database configuration missing at ...`, mọi API trả `500` | Chưa tạo `db.properties` trước khi build | Tạo file theo phần cấu hình, build và chép WAR lại |
| Không kết nối được Supabase | Dùng chuỗi Direct connection (chỉ chạy IPv6) hoặc Transaction pooler (cổng 6543) | Đổi sang Session pooler cổng 5432 |
| Chạy trên lớp mà mất mạng | Supabase cần Internet | Cài PostgreSQL trên laptop, chạy lại 2 file SQL, dùng 3 dòng cấu hình `localhost` có sẵn trong `db.properties.example` |
| Trang "Đơn của tôi" có nhiều đơn đã hủy lạ | Test hoặc Postman đã chạy trên CSDL này | Chạy lại `01_schema.sql` và `02_seed.sql` |

## Nguồn ảnh minh họa

Ảnh *Cơm tấm sườn bì chả* trên màn hình đăng nhập và đăng ký được tạo bằng OpenAI ImageGen ngày 02/12/2026 cho dự án Canteen Order của Nhóm 5. Bản dùng trong ứng dụng được chuyển từ PNG sang JPEG. [Xem ảnh canteen-rice.jpg](src/main/webapp/images/canteen-rice.jpg)
