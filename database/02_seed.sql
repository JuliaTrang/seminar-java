-- Canteen Order · dữ liệu mẫu. Chạy sau 01_schema.sql.
--
-- Tài khoản demo, giống wireframe và API contract, mật khẩu đều là canteen-demo:
--   minh@example.com   (có sẵn 1 đơn CANCELLED, dùng để thử hủy lại → 409 ORDER_NOT_PENDING)
--   trang@example.com  (dùng ở bước 6–7 kịch bản demo: hủy đơn của người khác → 403)

-- crypt() + gen_salt('bf') của pgcrypto tạo hash dạng $2a$, đúng loại jBCrypt đọc được.
-- Supabase bật sẵn pgcrypto; Postgres local thì lệnh này cài thêm.
-- Nếu Supabase báo "function gen_salt does not exist" thì sửa thành extensions.crypt / extensions.gen_salt.
CREATE EXTENSION IF NOT EXISTS pgcrypto;

INSERT INTO users (full_name, email, password_hash) VALUES
    ('Minh',  'minh@example.com',  crypt('canteen-demo', gen_salt('bf', 10))),
    ('Trang', 'trang@example.com', crypt('canteen-demo', gen_salt('bf', 10)));

INSERT INTO dishes (name, description, price, category, stock) VALUES
    ('Cơm tấm sườn bì chả',  'Sườn nướng, bì, chả trứng, kèm canh',    35000, 'mon-chinh', 30),
    ('Cơm gà xối mỡ',        'Đùi gà chiên giòn, cơm chiên nước gà',   35000, 'mon-chinh', 25),
    ('Cơm chiên dương châu', 'Cơm chiên trứng, lạp xưởng, đậu Hà Lan', 30000, 'mon-chinh', 20),
    ('Phở bò tái',           'Bò tái, hành lá, rau thơm',              40000, 'mon-chinh', 20),
    ('Bún bò Huế',           'Bò bắp, chả cua, giò heo',               40000, 'mon-chinh', 20),
    ('Bún chả Hà Nội',       'Chả nướng, nước mắm chua ngọt',          38000, 'mon-chinh', 15),
    ('Hủ tiếu Nam Vang',     'Tôm, thịt bằm, gan',                     35000, 'mon-chinh',  0),  -- hết món, để thử
    ('Bánh mì thịt',         'Pate, chả lụa, dưa leo',                 20000, 'mon-nhe',   40),
    ('Xôi gà',               'Xôi nếp, gà xé, hành phi',               20000, 'mon-nhe',   20),
    ('Bánh tráng trộn',      'Khô bò, trứng cút, rau răm',             15000, 'mon-nhe',   30),
    ('Trà đá',               'Trà xanh pha sẵn, ly lớn',                3000, 'do-uong',  100),
    ('Cà phê sữa đá',        'Phin truyền thống',                      18000, 'do-uong',   50),
    ('Trà sữa trân châu',    'Trân châu đen, ít ngọt',                 25000, 'do-uong',   30),
    ('Nước cam ép',          'Cam tươi, không đường',                  20000, 'do-uong',   20);

-- Một đơn cũ đã hủy của Minh. Tên và giá trong đơn lấy từ bảng dishes lúc chạy seed.
WITH new_order AS (
    INSERT INTO orders (user_id, status, created_at, cancelled_at)
    SELECT id, 'CANCELLED', now() - INTERVAL '1 day', now() - INTERVAL '1 day' + INTERVAL '5 minutes'
    FROM users
    WHERE email = 'minh@example.com'
    RETURNING id
)
INSERT INTO order_items (order_id, dish_id, dish_name, quantity, unit_price)
SELECT new_order.id, d.id, d.name, item.quantity, d.price
FROM new_order
CROSS JOIN (VALUES ('Cơm tấm sườn bì chả', 1), ('Trà đá', 2)) AS item (dish_name, quantity)
JOIN dishes d ON d.name = item.dish_name;
