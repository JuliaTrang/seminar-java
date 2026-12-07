# Canteen Order

## Nguồn ảnh minh họa

Ảnh *Cơm tấm sườn bì chả* trên màn hình đăng nhập và đăng ký được tạo bằng OpenAI ImageGen ngày 02/12/2026 cho dự án Canteen Order của Nhóm 5. Bản dùng trong ứng dụng được chuyển từ PNG sang JPEG. [Xem ảnh canteen-rice.jpg](src/main/webapp/images/canteen-rice.jpg)

## Wireframe và API contract

- [Wireframe tương tác](wireframe/index.html) đi qua sáu màn hình gồm thực đơn, chi tiết món, đăng ký, đăng nhập, giỏ hàng và đơn của tôi. Mở `wireframe/index.html` bằng trình duyệt để chạy với dữ liệu mô phỏng. Tài khoản mẫu `minh@example.com` hoặc `trang@example.com` dùng mật khẩu `canteen-demo`.
- [API contract MVP](docs/api-contract.md) mô tả 13 thao tác, JSON request/response, mã lỗi và ánh xạ giữa màn hình với endpoint. [OpenAPI 3.1](docs/openapi.yaml) có thể dùng để import vào Postman.

## Cấu hình kết nối PostgreSQL

Trước lần build đầu tiên, mở PowerShell ở thư mục repo. Nếu chưa có `src/main/resources/db.properties`, tạo file từ mẫu:

```powershell
Copy-Item -LiteralPath '.\src\main\resources\db.properties.example' -Destination '.\src\main\resources\db.properties'
```

Trong file vừa tạo, điền `jdbcUrl`, `username` và `password` của database. Với Supabase, lấy thông tin **Session pooler** trong mục **Connect**. Giữ file chứa mật khẩu trên máy cá nhân. Maven đóng gói file này vào `WEB-INF/classes/db.properties` trong WAR, nên mỗi khi đổi cấu hình, hãy build và triển khai lại WAR.

Khi ứng dụng khởi động, kiểm tra log Tomcat. Dòng `HikariCP connection pool started` xác nhận ứng dụng đã khởi tạo pool kết nối. Nếu thấy `Database configuration missing at /WEB-INF/classes/db.properties. Skipping HikariCP startup.`, kiểm tra lại tên và vị trí file trước khi build.

## Chạy Hello Servlet trên Windows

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

Mở [http://localhost:8080/canteen/hello](http://localhost:8080/canteen/hello). Kết quả mong đợi là HTTP `200 OK` với nội dung `Hello Servlet!`. Đổi cổng trong URL nếu cấu hình Tomcat dùng cổng khác. Nhấn Ctrl+C trong cửa sổ chạy Tomcat để dừng server.

Trên macOS hoặc Linux, dùng `./mvnw clean package` và chạy `"$CATALINA_HOME/bin/catalina.sh" run` sau khi chép WAR vào `$CATALINA_HOME/webapps`.

## Demo lifecycle và forward (SM7)

1. Khởi động Tomcat và tìm `HelloServlet initialized` trong log. Với `loadOnStartup = 1`, servlet được khởi tạo trước request đầu tiên.
2. Mở `/canteen/hello` để xem lời chào. Mở tiếp `/canteen/hello/missing`. Trình duyệt hiển thị trang “404 · Không tìm thấy trang” và giữ URL vừa nhập. Trong thẻ Network, request trả HTTP 404. Servlet dùng `RequestDispatcher.forward` để Tomcat đọc trang HTML trong `WEB-INF/errors` ngay trong request này.
3. Khi Tomcat đang chạy, dùng `python tests/hello_forward.py` để kiểm tra lời chào, trang lỗi và việc chặn truy cập trực tiếp vào file trong `WEB-INF`. Có thể truyền URL gốc của ứng dụng nếu dùng cổng hoặc context khác.
4. Dừng Tomcat và tìm `HelloServlet destroyed` trong log.
