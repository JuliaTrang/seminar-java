# Postman collection

[`canteen-order.postman_collection.json`](canteen-order.postman_collection.json) gồm 48 request cho 13 thao tác trong [API contract](../api-contract.md), cả trường hợp thành công lẫn các mã lỗi. Mỗi request có test kiểm tra status, `error.code` và cấu trúc `data`. Script chung ở mức collection kiểm tra mọi response JSON có `charset=UTF-8` và các route auth, giỏ, đơn có `Cache-Control: no-store`.

## Import và chạy

1. Chạy ứng dụng trên Tomcat theo [README](../../README.md) và tạo CSDL bằng `database/01_schema.sql` + `database/02_seed.sql`.
2. Trong Postman chọn **Import**, rồi chọn file `canteen-order.postman_collection.json`.
3. Mở collection **Canteen Order API**, chọn **Run collection** và giữ nguyên thứ tự thư mục 1 → 5.

Postman tự lưu cookie `JSESSIONID` và `CANTEEN_REMEMBER`, nên request sau dùng lại session của request trước. Vì vậy nên chạy cả collection, hoặc chạy thư mục 1 trước khi chạy riêng thư mục 3, 4.

Chạy bằng dòng lệnh (cần Node.js):

```powershell
npx newman run docs/postman/canteen-order.postman_collection.json
```

Thêm `--env-var baseUrl=http://localhost:9090/canteen` nếu Tomcat dùng cổng hoặc context path khác.

## Biến

| Biến | Giá trị mặc định | Ghi chú |
| --- | --- | --- |
| `baseUrl` | `http://localhost:8080/canteen` | Gồm cả context path của WAR |
| `demoEmail`, `otherEmail` | `minh@example.com`, `trang@example.com` | Hai tài khoản trong `02_seed.sql` |
| `demoPassword` | `canteen-demo` | Mật khẩu chung của hai tài khoản mẫu |
| `dishId`, `secondDishId`, `thirdDishId`, `soldOutDishId` | `1`, `2`, `3`, `7` | Cập nhật lại từ request "Danh sách món" |
| `newEmail`, `orderId`, `cancelledOrderId` | trống | Tự gán khi chạy |

## Các thư mục

| Thư mục | Nội dung | Phụ trách |
| --- | --- | --- |
| 1. Xác thực | Đăng ký email mới, trùng email (409), sai dữ liệu và trường lạ (400), `me`, đăng xuất (303 + `Location`), sai mật khẩu (401), sai `Content-Type` (415), JSON hỏng (400), sai method (405), đăng nhập có ghi nhớ (cookie `HttpOnly`, `SameSite=Lax`) | Minh |
| 2. Thực đơn | Danh sách, lọc danh mục, tìm không phân biệt hoa thường, kết quả rỗng, danh mục sai (400), chi tiết món, không tìm thấy (404), ID sai (400), sai method (405) | Trang |
| 3. Giỏ hàng | Xem, thêm món, món hết (409), số lượng sai (400), vượt 99 phần (400), đổi số lượng, món chưa có trong giỏ (404), xóa và xóa lặp lại | Minh |
| 4. Đơn hàng | Đặt đơn (201), giỏ trống (400), giỏ được xóa sau khi đặt, đơn của tôi, hủy đơn, hủy lại (409), không tồn tại (404), ID sai (400), sai method (405), `Origin` lạ (403) | Trang |
| 5. Phân quyền và đăng xuất | Đăng nhập tài khoản khác rồi hủy đơn của Minh (403), đăng xuất, gọi route cần đăng nhập (401) | Chung |

## Trạng thái ngày 06/12

Đã đối chiếu với Tomcat 10.1 + Supabase trên nhánh `trang/order-api` (gồm PR #5–#8). Thư mục 1, 2, 5 và các request đơn hàng không cần giỏ trả đúng như test.

Cart API (SM6) và `POST /api/orders` chưa có, nên thư mục 3 cùng 3 request "Đặt đơn", "Đặt đơn khi giỏ trống" và "Giỏ trống sau khi đặt" đang trả `404`. Khi hai phần này merge, các request đó phải chạy được mà không cần sửa collection. Khi chưa đặt được đơn, request "Hủy đơn" lấy đơn `PENDING` mới nhất của Minh, không có thì bỏ qua.

## Lưu ý

- Mỗi lần chạy tạo thêm một tài khoản `postman.<thời gian>@example.com` trong CSDL. Request "Hủy đơn" hủy đơn thật.
- Sửa collection trong Postman xong thì **Export** dạng Collection v2.1, ghi đè file này rồi commit.
