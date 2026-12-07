# Canteen Order · API contract MVP

Bản dự thảo theo mục 4 của kế hoạch Seminar Servlet Nhóm 5. Bảng API giữ nguyên method, route và quyền truy cập trong kế hoạch. Minh và Trang cần đối chiếu tên trường JSON, danh mục mẫu và quy tắc lưu dữ liệu với schema và SQL seed trước khi chốt. [Kế hoạch seminar](../Ke-hoach-Seminar-Servlet-Nhom-5.md) · [OpenAPI 3.1 để import vào Postman](openapi.yaml)

## Quy ước chung

- Route bắt đầu bằng `/api` và tương đối với context path của WAR. Với context `/canteen`, trình duyệt gọi `/canteen/api/dishes`. FE và API dùng cùng origin.
- Request có body dùng `Content-Type: application/json` và UTF-8. Response JSON dùng `Content-Type: application/json; charset=UTF-8`. Logout, xóa món khỏi giỏ, đặt đơn và hủy đơn gửi body rỗng.
- Response thành công có dạng `{"data": ...}`. Logout thành công trả `303 See Other` với header `Location` và body rỗng.
- ID là số nguyên dương trong phạm vi số nguyên an toàn của JavaScript. Tiền là số nguyên theo VND, ví dụ `35000` là 35.000 ₫. Các mốc thời gian API dùng ISO 8601 UTC.
- Client giữ nguyên kiểu dữ liệu JSON. Ví dụ `quantity` là số nguyên từ 1 đến 99, còn `rememberMe` là boolean. Giỏ lưu số lượng theo món. Backend tính giá và tổng tiền, rồi chụp giá và tên món vào từng dòng đơn khi đặt.
- Body JSON đúng cú pháp nhưng sai kiểu, thiếu trường bắt buộc, có trường ngoài contract hoặc dùng `null` cho trường bắt buộc trả `400 VALIDATION_ERROR`.
- Mảng rỗng là kết quả hợp lệ của menu và lịch sử đơn. Giỏ rỗng trả `{"data":{"items":[],"total":0}}`.
- JSON sai cú pháp trả `400 INVALID_JSON`. Media type sai trên thao tác nhận JSON trả `415 UNSUPPORTED_MEDIA_TYPE`. Method không hỗ trợ trả `405 METHOD_NOT_ALLOWED` kèm `Allow`. Lỗi ngoài dự kiến trả `500 INTERNAL_ERROR` với thông báo chung.

### Lỗi JSON

```json
{
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Dữ liệu chưa hợp lệ.",
    "fields": {
      "quantity": "Số lượng phải từ 1 đến 99."
    }
  }
}
```

FE xử lý theo mã máy đọc được `error.code`, dùng `error.message` hoặc thông báo giao diện tương ứng. `error.fields` là tùy chọn, mỗi khóa là tên trường. Route được bảo vệ trả `401 AUTH_REQUIRED` nếu request không khôi phục được danh tính. `403 ORDER_FORBIDDEN` dành cho trường hợp user đã đăng nhập nhưng không sở hữu đơn. Body lỗi vẫn là JSON.

### Session và cookie

- Đăng ký, đăng nhập hoặc khôi phục đăng nhập thành công tạo session xác thực. Nếu đã có session ẩn danh, đổi session ID trước khi lưu user. Session có timeout không hoạt động đề xuất 30 phút. Giỏ nằm trong session hiện tại và bắt đầu trống ở session mới.
- `JSESSIONID` là cookie session do Tomcat quản lý. Khi chọn ghi nhớ, login cấp thêm cookie `CANTEEN_REMEMBER` có thời hạn đề xuất 7 ngày. Cookie chứa token ngẫu nhiên. Backend lưu bản băm và thời điểm hết hạn. Có thể dùng hai cột bổ sung trên `users` để giữ thiết kế 4 bảng. Với phương án này, mỗi tài khoản có một token ghi nhớ còn hiệu lực.
- Cả hai cookie dùng `HttpOnly`, `SameSite=Lax`, `Path` phủ context ứng dụng và `Secure` khi chạy HTTPS. FE gọi cùng origin bằng `fetch` với cookie cùng origin. Với request thay đổi trạng thái có header `Origin`, backend trả `403 ORIGIN_NOT_ALLOWED` nếu giá trị khác origin của ứng dụng.
- Khi session hết hạn, token ghi nhớ hợp lệ có thể tạo session mới với giỏ trống. Logout thu hồi token ghi nhớ của trình duyệt hiện tại, hủy session và hết hạn cookie. Các response của auth, giỏ và đơn dùng `Cache-Control: no-store`.

## Danh sách thao tác

| # | Method | Route | Quyền | Thành công | Phụ trách backend |
| --- | --- | --- | --- | --- | --- |
| 1 | POST | `/api/auth/register` | Công khai | 201 | Minh |
| 2 | POST | `/api/auth/login` | Công khai | 200 | Minh |
| 3 | POST | `/api/auth/logout` | Đã đăng nhập | 303 | Minh |
| 4 | GET | `/api/auth/me` | Đã đăng nhập | 200 | Minh |
| 5 | GET | `/api/dishes` | Công khai | 200 | Trang |
| 6 | GET | `/api/dishes/{id}` | Công khai | 200 | Trang |
| 7 | GET | `/api/cart` | Đã đăng nhập | 200 | Minh |
| 8 | POST | `/api/cart/items` | Đã đăng nhập | 200 | Minh |
| 9 | PUT | `/api/cart/items/{dishId}` | Đã đăng nhập | 200 | Minh |
| 10 | DELETE | `/api/cart/items/{dishId}` | Đã đăng nhập | 200 | Minh |
| 11 | POST | `/api/orders` | Đã đăng nhập | 201 | Trang |
| 12 | GET | `/api/orders/my` | Đã đăng nhập | 200 | Trang |
| 13 | PUT | `/api/orders/{id}/cancel` | Đã đăng nhập | 200 | Trang |

## Xác thực

### POST `/api/auth/register`

Body bắt buộc. `name` dài 2–100 ký tự sau khi bỏ khoảng trắng đầu/cuối. `email` hợp lệ, tối đa 254 ký tự, được trim và chuẩn hóa chữ thường để kiểm tra trùng. `password` dài từ 8 ký tự và tối đa 72 byte UTF-8 theo giới hạn BCrypt. Trường nhập lại mật khẩu do FE kiểm tra.

```json
{
  "name": "Minh",
  "email": "minh@example.com",
  "password": "canteen-demo"
}
```

**201** · Tạo tài khoản, lưu mật khẩu đã hash và đăng nhập qua session. Đăng ký chưa cấp cookie ghi nhớ.

```json
{
  "data": {
    "id": 7,
    "name": "Minh",
    "email": "minh@example.com"
  }
}
```

**Lỗi** · `400 VALIDATION_ERROR` với dữ liệu không hợp lệ. `409 EMAIL_ALREADY_EXISTS` nếu email chuẩn hóa đã tồn tại.

### POST `/api/auth/login`

Body cần `email` theo định dạng của đăng ký và `password` là chuỗi khác rỗng, tối đa 72 byte UTF-8. `rememberMe` mặc định là `false` nếu thiếu.

```json
{
  "email": "minh@example.com",
  "password": "canteen-demo",
  "rememberMe": true
}
```

**200** · Cấp session. `rememberMe: true` cấp hoặc thay token ghi nhớ. `false` xóa cookie ghi nhớ hiện tại và thu hồi token tương ứng nếu hợp lệ. Nếu đổi tài khoản trong cùng trình duyệt, hủy session cũ và bắt đầu giỏ trống.

```json
{
  "data": {
    "id": 7,
    "name": "Minh",
    "email": "minh@example.com"
  }
}
```

**Lỗi** · `400 VALIDATION_ERROR` nếu dữ liệu không hợp lệ. `401 INVALID_CREDENTIALS` cho cả email không tồn tại và mật khẩu sai.

### POST `/api/auth/logout`

Body rỗng. Hủy session và giỏ của session, thu hồi token ghi nhớ gắn với cookie hiện tại, rồi hết hạn cookie.

```http
HTTP/1.1 303 See Other
Location: /canteen/
```

`Location` dẫn đến trang thực đơn theo context thực tế. FE gửi bằng form `POST` để trình duyệt tự chuyển trang bằng `GET`. Khi phiên đã hết hạn, gửi form vẫn xóa cookie và trả `303`. Lời gọi API ngoài luồng form trả `401 AUTH_REQUIRED` nếu chưa đăng nhập.

### GET `/api/auth/me`

**200**

```json
{
  "data": {
    "id": 7,
    "name": "Minh",
    "email": "minh@example.com"
  }
}
```

**Lỗi** · `401 AUTH_REQUIRED`. FE gọi khi cần xác định trạng thái đăng nhập lúc mở trang.

## Thực đơn

### GET `/api/dishes`

Ví dụ `GET /api/dishes?category=mon-chinh&q=c%C6%A1m%20g%C3%A0`.

| Query param | Quy tắc |
| --- | --- |
| `category` | Tùy chọn. Bỏ qua nếu rỗng. Giá trị đề xuất gồm `mon-chinh`, `mon-nhe`, `do-uong`. |
| `q` | Tùy chọn. Trim, tối đa 100 ký tự. Tìm chuỗi con theo tên, bỏ qua hoa/thường và giữ dấu tiếng Việt. Bỏ qua nếu rỗng. |

Khi truyền cả hai tham số, mỗi món phải thỏa cả hai. Danh sách sắp xếp theo `id` tăng dần. `available: false` hiển thị món hết với nút thêm bị khóa. `imageUrl` là đường dẫn ảnh hoặc `null` để FE dùng ảnh giữ chỗ.

**200**

```json
{
  "data": [
    {
      "id": 1,
      "name": "Cơm gà xối mỡ",
      "category": "mon-chinh",
      "price": 35000,
      "imageUrl": null,
      "available": true
    }
  ]
}
```

**Lỗi** · `400 VALIDATION_ERROR` nếu danh mục không hợp lệ hoặc từ khóa quá dài. Không có kết quả trả `200` với `data: []`.

### GET `/api/dishes/{id}`

**200** · Cùng cấu trúc món trong danh sách, thêm `description` là chuỗi mô tả.

```json
{
  "data": {
    "id": 1,
    "name": "Cơm gà xối mỡ",
    "category": "mon-chinh",
    "description": "Cơm nóng, đùi gà giòn, dưa leo và nước mắm chua ngọt.",
    "price": 35000,
    "imageUrl": null,
    "available": true
  }
}
```

**Lỗi** · `400 VALIDATION_ERROR` nếu ID sai định dạng. `404 DISH_NOT_FOUND` nếu ID hợp lệ nhưng không tìm thấy món.

## Giỏ hàng

### Quy ước giữa Cart API (SM6) và Order API (ST5)

Giỏ thuộc `HttpSession` đã đăng nhập. Attribute `cart` có kiểu `Map<Long, Integer>`. Mỗi khóa là `dishId`, giá trị là số lượng từ 1 đến 99. Giỏ giữ thứ tự thêm món. Khi chưa có attribute, đọc giỏ trả map rỗng. Giá, tên và tình trạng còn bán được đọc từ bảng `dishes`.

Cart API và `POST /api/orders` cùng dùng `synchronized (session)` trên session hiện tại. Khi đặt đơn, giữ khóa từ lúc đọc `SessionCart.snapshot(session)` đến khi transaction kết thúc. Chỉ gọi `SessionCart.clear(session)` sau khi DB commit thành công. Khi rollback, giỏ vẫn còn nguyên để khách chỉnh sửa hoặc đặt lại.

### Dữ liệu trả về

Bốn thao tác dùng cùng cấu trúc giỏ sau khi xử lý. `price` là giá hiện hành của một phần, `subtotal = price × quantity` và `total` là tổng các dòng. MVP giữ bản ghi món và dùng `available` để đánh dấu hết món, nên một món đang có trong giỏ vẫn hiện để khách có thể xóa.

### GET `/api/cart`

**200**

```json
{
  "data": {
    "items": [
      {
        "dishId": 1,
        "name": "Cơm gà xối mỡ",
        "price": 35000,
        "quantity": 2,
        "subtotal": 70000,
        "available": true
      }
    ],
    "total": 70000
  }
}
```

**Lỗi** · `401 AUTH_REQUIRED`.

### POST `/api/cart/items`

`quantity` là số phần muốn thêm. Nếu món đã có, cộng vào số lượng hiện tại. Nút thêm trong wireframe gửi `quantity: 1` mỗi lần.

```json
{
  "dishId": 1,
  "quantity": 1
}
```

**200** · Trả toàn bộ giỏ sau khi thêm, cùng mẫu `GET /api/cart`.

```json
{
  "data": {
    "items": [
      {
        "dishId": 1,
        "name": "Cơm gà xối mỡ",
        "price": 35000,
        "quantity": 1,
        "subtotal": 35000,
        "available": true
      }
    ],
    "total": 35000
  }
}
```

**Lỗi** · `400 VALIDATION_ERROR` nếu ID hoặc số lượng gửi lên không hợp lệ. `400 CART_QUANTITY_LIMIT` nếu tổng phần của món vượt 99 sau khi cộng. `401 AUTH_REQUIRED`, `404 DISH_NOT_FOUND` nếu món không tồn tại, `409 DISH_UNAVAILABLE` nếu món đã hết.

### PUT `/api/cart/items/{dishId}`

`quantity` là số phần mới của một dòng đang có. Dùng DELETE để xóa dòng.

```json
{
  "quantity": 2
}
```

**200** · Trả toàn bộ giỏ sau khi thay số lượng. Ví dụ với một dòng số lượng 2, response giống mẫu `GET /api/cart`.

**Lỗi** · `400 VALIDATION_ERROR` nếu ID hoặc số lượng không hợp lệ, `401 AUTH_REQUIRED`, `404 CART_ITEM_NOT_FOUND` nếu giỏ chưa có dòng này. `409 DISH_UNAVAILABLE` nếu tăng số lượng của món đã hết. Khách vẫn có thể giảm hoặc xóa món.

### DELETE `/api/cart/items/{dishId}`

Body rỗng. Xóa món theo ID khỏi giỏ. Lặp lại với cùng ID vẫn thành công và trả giỏ hiện tại.

**200** · Ví dụ sau khi xóa dòng cuối cùng.

```json
{
  "data": {
    "items": [],
    "total": 0
  }
}
```

**Lỗi** · `400 VALIDATION_ERROR` nếu ID sai định dạng, `401 AUTH_REQUIRED`.

## Đơn hàng

| Giá trị API | Nhãn giao diện | Quy tắc |
| --- | --- | --- |
| `PENDING` | Chờ | Trạng thái ban đầu, được hủy bởi chủ đơn. |
| `CANCELLED` | Đã hủy | Trạng thái sau khi chủ đơn hủy, giữ lại trong lịch sử. |

Mỗi đơn trả `id`, `status`, `createdAt`, `total` và `items`. Dòng đơn trả `dishId`, `name`, `price`, `quantity`, `subtotal`. Tên món và giá lấy từ dữ liệu đã ghi khi đặt để lịch sử hiển thị ổn định sau khi thực đơn thay đổi.

### POST `/api/orders`

Body rỗng. Backend đọc giỏ từ session, kiểm tra lại món còn bán và tính tổng từ giá hiện hành. Ghi đơn và từng dòng trong cùng transaction, rồi chỉ xóa giỏ sau khi commit thành công. Nếu ghi thất bại, giữ giỏ. Các request cập nhật giỏ và đặt đơn trong cùng session cần được tuần tự hóa để hai request đặt đơn cùng lúc không tạo hai đơn từ cùng một giỏ. FE khóa nút Đặt đơn trong lúc chờ response.

**201**

```json
{
  "data": {
    "id": 1001,
    "status": "PENDING",
    "createdAt": "2026-11-28T08:30:00Z",
    "total": 70000,
    "items": [
      {
        "dishId": 1,
        "name": "Cơm gà xối mỡ",
        "price": 35000,
        "quantity": 2,
        "subtotal": 70000
      }
    ]
  }
}
```

**Lỗi** · `400 CART_EMPTY` nếu giỏ rỗng, `401 AUTH_REQUIRED`, `409 DISH_UNAVAILABLE` nếu một món trong giỏ đã hết khi đặt. Với `409`, FE tải lại giỏ để khách thấy món cần bỏ.

### GET `/api/orders/my`

Lấy đơn theo user trong session. Sắp xếp mới nhất trước theo `createdAt`, rồi theo `id` giảm dần nếu cùng thời điểm.

**200**

```json
{
  "data": [
    {
      "id": 1001,
      "status": "PENDING",
      "createdAt": "2026-11-28T08:30:00Z",
      "total": 70000,
      "items": [
        {
          "dishId": 1,
          "name": "Cơm gà xối mỡ",
          "price": 35000,
          "quantity": 2,
          "subtotal": 70000
        }
      ]
    }
  ]
}
```

**Lỗi** · `401 AUTH_REQUIRED`.

### PUT `/api/orders/{id}/cancel`

Body rỗng. Backend kiểm tra lần lượt đơn có tồn tại, thuộc user hiện tại và còn `PENDING`. Cập nhật trạng thái kèm điều kiện chủ đơn và trạng thái trong cùng thao tác DB để hai request hủy đồng thời chỉ có một request thành công.

**200** · Cùng cấu trúc đơn đã đặt, với `status: "CANCELLED"`.

```json
{
  "data": {
    "id": 1001,
    "status": "CANCELLED",
    "createdAt": "2026-11-28T08:30:00Z",
    "total": 70000,
    "items": [
      {
        "dishId": 1,
        "name": "Cơm gà xối mỡ",
        "price": 35000,
        "quantity": 2,
        "subtotal": 70000
      }
    ]
  }
}
```

**Lỗi** · `400 VALIDATION_ERROR` nếu ID sai định dạng, `401 AUTH_REQUIRED`, `404 ORDER_NOT_FOUND` nếu không có đơn, `403 ORDER_FORBIDDEN` nếu đơn của user khác, `409 ORDER_NOT_PENDING` nếu đơn của user hiện tại đã hủy.

## Đối chiếu với wireframe

Mở trực tiếp `wireframe/index.html` để chạy với dữ liệu mô phỏng. Hai tài khoản mẫu `minh@example.com` và `trang@example.com` cùng dùng mật khẩu `canteen-demo`. Giỏ mô phỏng nằm trong tab hiện tại. Tài khoản đăng ký thử và lịch sử đơn lưu trong trình duyệt. Tùy chọn ghi nhớ mô phỏng thời hạn 7 ngày và được xóa khi đăng xuất. [Mở wireframe](../wireframe/index.html)

| Màn hình | Hành động | API khi tích hợp |
| --- | --- | --- |
| Thực đơn | Mở, tìm theo tên, lọc danh mục | `GET /api/dishes` |
| Thực đơn / Chi tiết món | Thêm một phần, hoặc chuyển sang đăng nhập nếu nhận `AUTH_REQUIRED` | `POST /api/cart/items` |
| Chi tiết món | Mở từ tên món hoặc ô ảnh | `GET /api/dishes/{id}` |
| Đăng nhập | Đăng nhập, tùy chọn ghi nhớ | `POST /api/auth/login` |
| Đăng ký | Kiểm tra nhập lại mật khẩu, tạo tài khoản | `POST /api/auth/register` |
| Giỏ hàng | Xem, sửa số lượng, xóa món | `GET /api/cart`, `PUT /api/cart/items/{dishId}`, `DELETE /api/cart/items/{dishId}` |
| Giỏ hàng | Đặt đơn, chuyển sang Đơn của tôi khi nhận `201` | `POST /api/orders` |
| Đơn của tôi | Mở danh sách, xác nhận hủy đơn `PENDING` | `GET /api/orders/my`, `PUT /api/orders/{id}/cancel` |
| Điều hướng chung | Kiểm tra đăng nhập, cập nhật số lượng giỏ, đăng xuất | `GET /api/auth/me`, `GET /api/cart` khi đã đăng nhập, `POST /api/auth/logout` |

Nếu khách bấm thêm món trước khi đăng nhập, FE giữ thao tác thêm và màn hình hiện tại. Sau khi xác thực thành công, FE gửi lại đúng một lần rồi quay về màn hình đó. Khi giỏ hoặc đơn của tôi yêu cầu đăng nhập, FE chỉ mở lại màn hình tương ứng. Request đặt đơn và hủy đơn cần khách chủ động bấm lại nếu session hết hạn.

Trước khi đóng băng contract, đối chiếu tên trường và mã danh mục với SQL seed, kiểm tra schema giữ được tên và giá chụp của dòng đơn, và thống nhất cách lưu token ghi nhớ trong bảng `users`.
