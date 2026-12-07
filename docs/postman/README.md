# Postman collection

[`canteen-order.postman_collection.json`](canteen-order.postman_collection.json) gồm 52 request cho 13 thao tác trong [API contract](../api-contract.md), cả trường hợp thành công lẫn các mã lỗi. Mỗi request có test kiểm tra status, `error.code` và cấu trúc `data`. Script chung ở mức collection kiểm tra mọi response JSON có `charset=UTF-8` và các route auth, giỏ, đơn có `Cache-Control: no-store`.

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
| 4. Đơn hàng | Đặt đơn khi món không đủ phần (409, giỏ giữ nguyên), đặt đơn (201), giỏ trống (400), giỏ được xóa sau khi đặt, đơn của tôi, hủy đơn, hủy lại (409), không tồn tại (404), ID sai (400), sai method (405), `Origin` lạ (403) | Trang |
| 5. Phân quyền và đăng xuất | Đăng nhập tài khoản khác rồi hủy đơn của Minh (403), đăng xuất, gọi route cần đăng nhập (401) | Chung |

## Kết quả chạy ngày 07/12

Chạy `npx newman run` (Newman 6) trên Tomcat 10.1.62 + Supabase, WAR build từ nhánh `trang/cart-page`. Nhánh này gồm #9 (Cart API) và #11–#14, nên có đủ 13 thao tác.

| Mục | Đã chạy | Lỗi |
| --- | --- | --- |
| Request | 52 | 0 |
| Test script | 104 | 0 |
| Assertion | 192 | 0 |

Đơn tạo ra trong lần chạy đã được request "Hủy đơn" hủy. Đọc lại bảng `dishes` sau khi chạy thì `stock` từng món vẫn bằng seed.

Trên `main` hiện tại, thư mục 3 và các request đặt đơn ở thư mục 4 vẫn trả `404`. Cart API cần #9 đã merge, còn `POST /api/orders` cần cả #9 và #13. Khi chưa đặt được đơn, request "Hủy đơn" lấy đơn `PENDING` mới nhất của Minh, không có thì bỏ qua.

## Lưu ý

- Mỗi lần chạy tạo thêm một tài khoản `postman.<thời gian>@example.com` trong CSDL.
- Request "Hủy đơn" hủy đơn thật. Bản ở #13 trả lại `stock` khi hủy (đang chờ chốt), nên chạy cả collection xong `stock` về như trước. Nếu bỏ phần này, mỗi lần chạy món thứ nhất mất 3 phần.
- Request "Đặt đơn khi không đủ phần" đặt 99 phần món thứ nhất, nên cần món này còn dưới 99 phần. Seed đáp ứng điều này (món 1 có 30 phần).
- Sửa collection trong Postman xong thì **Export** dạng Collection v2.1, ghi đè file này rồi commit.
