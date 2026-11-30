-- Canteen Order · schema PostgreSQL 16 (Supabase)
-- Chạy file này trước, rồi tới 02_seed.sql (Supabase Dashboard → SQL Editor, hoặc psql).
-- CẢNH BÁO: lệnh DROP ngay dưới xóa cả 4 bảng lẫn dữ liệu để tạo lại từ đầu.
--
-- Giỏ hàng KHÔNG có bảng: giỏ nằm trong HttpSession (mục 3 của kế hoạch).
-- Khi đặt đơn, Order API chép giỏ vào orders + order_items trong một transaction.

DROP TABLE IF EXISTS order_items, orders, dishes, users;

CREATE TABLE users (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    full_name           VARCHAR(100) NOT NULL,
    gender              VARCHAR(10)  CHECK (gender IN ('MALE', 'FEMALE', 'OTHER')),
    birth_date          DATE,
    email               VARCHAR(255) NOT NULL UNIQUE
                        CHECK (email = lower(email)),   -- Java đổi email về chữ thường trước khi lưu và tìm
    password_hash       VARCHAR(60)  NOT NULL,          -- BCrypt (jBCrypt) luôn dài 60 ký tự
    remember_token_hash VARCHAR(64),                    -- SHA-256 của token trong cookie remember-me
    remember_expires_at TIMESTAMPTZ,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE dishes (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(100) NOT NULL UNIQUE,
    description TEXT,
    price       INTEGER      NOT NULL CHECK (price > 0),            -- VNĐ, không có phần lẻ
    category    VARCHAR(20)  NOT NULL
                CHECK (category IN ('com', 'bun-pho', 'an-vat', 'do-uong')),
    stock       INTEGER      NOT NULL DEFAULT 0 CHECK (stock >= 0), -- số phần còn bán, 0 = hết món
    image_url   VARCHAR(500),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX dishes_category_idx ON dishes (category);

CREATE TABLE orders (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id      BIGINT      NOT NULL REFERENCES users (id),
    -- MVP không có trang quản lý: đơn mới là PENDING, khách chỉ hủy được khi còn PENDING.
    -- DONE chỉ có trong dữ liệu mẫu, để thử trường hợp hủy đơn không hợp lệ.
    status       VARCHAR(10) NOT NULL DEFAULT 'PENDING'
                 CHECK (status IN ('PENDING', 'DONE', 'CANCELLED')),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    cancelled_at TIMESTAMPTZ,
    CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL))
);

CREATE INDEX orders_user_idx ON orders (user_id, created_at DESC);

CREATE TABLE order_items (
    order_id   BIGINT  NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    dish_id    BIGINT  NOT NULL REFERENCES dishes (id),
    quantity   INTEGER NOT NULL CHECK (quantity > 0),
    unit_price INTEGER NOT NULL CHECK (unit_price > 0),  -- giá lúc đặt: món đổi giá sau thì đơn cũ vẫn đúng
    PRIMARY KEY (order_id, dish_id)
);

-- Supabase tự mở mọi bảng trong schema public ra REST API cho ai có anon key.
-- Bật RLS mà không tạo policy nào = chặn hết đường đó. Servlet kết nối bằng JDBC
-- với user postgres (chủ bảng) nên không bị RLS chặn. Trên Postgres local thì vô hại.
ALTER TABLE users       ENABLE ROW LEVEL SECURITY;
ALTER TABLE dishes      ENABLE ROW LEVEL SECURITY;
ALTER TABLE orders      ENABLE ROW LEVEL SECURITY;
ALTER TABLE order_items ENABLE ROW LEVEL SECURITY;
