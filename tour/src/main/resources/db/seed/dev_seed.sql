-- Dev seed data: ~50 rows per table. Idempotent-ish via WHERE NOT EXISTS guards.
-- Run once with psql; not a Flyway migration.

BEGIN;

-- accounts (50)
INSERT INTO accounts (username, password, account_email, email_verified, status, role_id, account_created_at)
SELECT
  'seeduser' || g,
  '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy',
  'seeduser' || g || '@example.com',
  1::smallint, 1::smallint,
  (SELECT account_role_id FROM account_roles WHERE role_name = 'ROLE_USER' LIMIT 1),
  NOW() - ((g % 60) || ' days')::interval
FROM generate_series(1, 50) AS g
WHERE NOT EXISTS (SELECT 1 FROM accounts a WHERE a.username = 'seeduser' || g);

-- accommodations (50)
INSERT INTO accommodations (accommodation_name, location, rating, price_per_night, accommodation_type)
SELECT
  'Seed Accommodation ' || g,
  'City ' || g,
  (g % 6)::numeric,
  (80 + g * 3)::numeric,
  (ARRAY['HOTEL', 'RESORT', 'HOMESTAY'])[1 + (g % 3)]
FROM generate_series(1, 50) AS g
WHERE NOT EXISTS (SELECT 1 FROM accommodations a WHERE a.accommodation_name = 'Seed Accommodation ' || g);

-- travel_vehicles (50)
INSERT INTO travel_vehicles (vehicle_type, capacity, rental_price_per_day)
SELECT
  (ARRAY['Bus', 'Van', 'SUV'])[1 + (g % 3)],
  8 + (g % 33),
  (60 + g * 2)::numeric
FROM generate_series(1, 50) AS g
WHERE NOT EXISTS (
  SELECT 1 FROM travel_vehicles v
  WHERE v.vehicle_type = (ARRAY['Bus', 'Van', 'SUV'])[1 + (g % 3)]
    AND v.capacity = 8 + (g % 33)
    AND v.rental_price_per_day = (60 + g * 2)::numeric
);

-- tour_guides (50)
INSERT INTO tour_guides (tour_guide_name, tour_guide_email, tour_guide_phone, tour_guide_experience_years)
SELECT
  'Seed Guide ' || g,
  'guide' || g || '@example.com',
  '09' || lpad(g::text, 8, '0'),
  g % 15
FROM generate_series(1, 50) AS g
WHERE NOT EXISTS (SELECT 1 FROM tour_guides tg WHERE tg.tour_guide_name = 'Seed Guide ' || g);

-- tourist_destinations (50)
INSERT INTO tourist_destinations (destination_name, location, description, entry_fee)
SELECT
  'Seed Destination ' || g,
  'Province ' || g,
  'Description for destination ' || g,
  (g * 2)::numeric
FROM generate_series(1, 50) AS g
WHERE NOT EXISTS (SELECT 1 FROM tourist_destinations td WHERE td.destination_name = 'Seed Destination ' || g);

-- promotions (50)
INSERT INTO promotions (promotion_name, discount_percentage, start_date, end_date, description)
SELECT
  'Seed Promo ' || g,
  (g % 31)::numeric,
  CURRENT_DATE - 10,
  CURRENT_DATE + 30,
  'Promo ' || g
FROM generate_series(1, 50) AS g
WHERE NOT EXISTS (SELECT 1 FROM promotions p WHERE p.promotion_name = 'Seed Promo ' || g);

-- tours (50)
INSERT INTO tours (tour_name, tour_description, tour_status, accommodation_id, tour_guide_id, promotion_id, tour_duration_days)
SELECT
  'Seed Tour ' || g,
  'Itinerary A|Itinerary B|Itinerary C',
  'OPEN',
  (SELECT accommodation_id FROM accommodations ORDER BY accommodation_id OFFSET ((g - 1) % (SELECT count(*) FROM accommodations)) LIMIT 1),
  (SELECT tour_guide_id FROM tour_guides ORDER BY tour_guide_id OFFSET ((g - 1) % (SELECT count(*) FROM tour_guides)) LIMIT 1),
  (SELECT promotion_id FROM promotions ORDER BY promotion_id OFFSET ((g - 1) % (SELECT count(*) FROM promotions)) LIMIT 1),
  3 + (g % 7)
FROM generate_series(1, 50) AS g
WHERE NOT EXISTS (SELECT 1 FROM tours t WHERE t.tour_name = 'Seed Tour ' || g);

-- tour_images (one per seeded tour)
INSERT INTO tour_images (image_url, tour_id)
SELECT
  (ARRAY[
    '/images/tour-hoi-an.jpg',
    '/images/destination-nha-trang.jpg',
    '/images/tour-lan-ha.jpg',
    '/images/tour-sa-pa.jpg',
    '/images/tour-ninh-binh.jpg',
    '/images/tour-hue.jpg'
  ])[1 + (t.tour_id % 6)],
  t.tour_id
FROM tours t
WHERE t.tour_name LIKE 'Seed Tour %'
  AND NOT EXISTS (SELECT 1 FROM tour_images ti WHERE ti.tour_id = t.tour_id);

-- tour_destinations (one per seeded tour)
INSERT INTO tour_destinations (tour_id, destination_id)
SELECT
  t.tour_id,
  (SELECT destination_id FROM tourist_destinations ORDER BY destination_id OFFSET ((t.tour_id - 1) % (SELECT count(*) FROM tourist_destinations)) LIMIT 1)
FROM tours t
WHERE t.tour_name LIKE 'Seed Tour %'
ON CONFLICT DO NOTHING;

-- tour_vehicles (one per seeded tour)
INSERT INTO tour_vehicles (tour_id, vehicle_id)
SELECT
  t.tour_id,
  (SELECT vehicle_id FROM travel_vehicles ORDER BY vehicle_id OFFSET ((t.tour_id - 1) % (SELECT count(*) FROM travel_vehicles)) LIMIT 1)
FROM tours t
WHERE t.tour_name LIKE 'Seed Tour %'
ON CONFLICT DO NOTHING;

-- tour_departures (one per seeded tour, future dates)
INSERT INTO tour_departures (tour_id, departure_start_date, departure_end_date, departure_capacity, departure_booked_slots, departure_price, departure_meeting_point, departure_status)
SELECT
  t.tour_id,
  (CURRENT_DATE + (((t.tour_id % 60)::int + 7)))::timestamp + interval '8 hours',
  (CURRENT_DATE + (((t.tour_id % 60)::int + 7)))::timestamp + interval '8 hours' + ((t.tour_duration_days)::text || ' days')::interval,
  20 + (t.tour_id % 31),
  0,
  (100 + (t.tour_id % 40) * 10)::numeric,
  'Meeting point ' || t.tour_id,
  'OPEN'
FROM tours t
WHERE t.tour_name LIKE 'Seed Tour %'
  AND NOT EXISTS (SELECT 1 FROM tour_departures d WHERE d.tour_id = t.tour_id);

-- customers (50)
INSERT INTO customers (customer_name, customer_email, customer_phone, customer_address, account_id)
SELECT
  'Seed Customer ' || g,
  'seedcust' || g || '@example.com',
  '09' || lpad((10000000 + g)::text, 8, '0'),
  'Address ' || g,
  (SELECT account_id FROM accounts WHERE username = 'seeduser' || g LIMIT 1)
FROM generate_series(1, 50) AS g
WHERE NOT EXISTS (SELECT 1 FROM customers c WHERE c.customer_name = 'Seed Customer ' || g);

-- bookings (50)
INSERT INTO bookings (booking_code, account_id, departure_id, booking_guest_count, booking_unit_price, booking_subtotal, booking_discount_amount, booking_total_amount, booking_status, booking_note, booking_created_at)
SELECT
  'BK-20261101-' || lpad(g::text, 4, '0'),
  (SELECT account_id FROM accounts WHERE username = 'seeduser' || g LIMIT 1),
  d.departure_id,
  1 + (g % 4),
  d.departure_price,
  d.departure_price * (1 + (g % 4)),
  0,
  d.departure_price * (1 + (g % 4)),
  'PENDING',
  'Seed booking ' || g,
  NOW() - ((g % 72) || ' hours')::interval
FROM generate_series(1, 50) AS g
JOIN LATERAL (
  SELECT departure_id, departure_price
  FROM tour_departures
  WHERE departure_status = 'OPEN'
  ORDER BY departure_id
  OFFSET ((g - 1) % (SELECT count(*) FROM tour_departures WHERE departure_status = 'OPEN'))
  LIMIT 1
) d ON true
WHERE NOT EXISTS (SELECT 1 FROM bookings b WHERE b.booking_code = 'BK-20261101-' || lpad(g::text, 4, '0'));

-- travelers (one per seeded booking)
INSERT INTO travelers (booking_id, traveler_name, traveler_gender, traveler_id_document)
SELECT
  b.booking_id,
  'Traveler ' || b.booking_id,
  (ARRAY['MALE', 'FEMALE', 'OTHER'])[1 + (b.booking_id % 3)],
  'ID' || b.booking_id
FROM bookings b
WHERE b.booking_code LIKE 'BK-20261101-%'
  AND NOT EXISTS (SELECT 1 FROM travelers t WHERE t.booking_id = b.booking_id);

-- payments (one per seeded booking)
INSERT INTO payments (booking_id, payment_amount, payment_method, payment_provider_txn_id, payment_status, payment_paid_at, payment_created_at)
SELECT
  b.booking_id,
  b.booking_total_amount,
  (ARRAY['CASH', 'VNPAY', 'MOMO', 'CARD'])[1 + (b.booking_id % 4)],
  CASE WHEN (b.booking_id % 2) = 0 THEN 'TXN-' || b.booking_id ELSE NULL END,
  CASE WHEN (b.booking_id % 2) = 0 THEN 'SUCCESS' ELSE 'PENDING' END,
  CASE WHEN (b.booking_id % 2) = 0 THEN NOW() ELSE NULL END,
  NOW()
FROM bookings b
WHERE b.booking_code LIKE 'BK-20261101-%'
  AND NOT EXISTS (SELECT 1 FROM payments p WHERE p.booking_id = b.booking_id);

-- invoices (one per seeded booking)
INSERT INTO invoices (status, discount_amount, tax_amount, service_fee, total_amount, payment_method, customer_name, customer_phone, customer_email, booking_id)
SELECT
  'UNPAID',
  0, 0, 0, b.booking_total_amount,
  'CASH', 'Seed Customer', NULL, NULL, b.booking_id
FROM bookings b
WHERE b.booking_code LIKE 'BK-20261101-%'
  AND NOT EXISTS (SELECT 1 FROM invoices i WHERE i.booking_id = b.booking_id);

-- ============================================================
-- Demo catalogue + sign-in-able demo accounts (idempotent).
-- All demo accounts use password: demo1234 (bcrypt, cost 10).
-- ============================================================

-- demo accounts (password: demo1234)
INSERT INTO accounts (username, password, account_email, email_verified, status, role_id, account_created_at)
SELECT v.username,
       '$2a$10$Cs/KYx3OnHMHE5kOGBrcfeZ4RcyMV3MQhLZCv5kud4s0Ux8/iRBnC',
       v.email, 1::smallint, 1::smallint,
       (SELECT account_role_id FROM account_roles WHERE role_name = v.role_name),
       NOW() - ((v.ord * 7) || ' days')::interval
FROM (VALUES
  ('demo_user1', 'demo1@example.com', 'ROLE_USER', 1),
  ('demo_user2', 'demo2@example.com', 'ROLE_USER', 2),
  ('demo_user3', 'demo3@example.com', 'ROLE_USER', 3),
  ('demo_admin', 'admin@example.com', 'ROLE_ADMIN', 4),
  ('demo_staff', 'staff@example.com', 'ROLE_STAFF', 5)
) AS v(username, email, role_name, ord)
WHERE NOT EXISTS (SELECT 1 FROM accounts a WHERE a.username = v.username);

-- demo promotions
INSERT INTO promotions (promotion_name, discount_percentage, start_date, end_date, description, promotion_code, is_active, usage_limit, used_count, min_order_amount)
SELECT v.name, v.pct, CURRENT_DATE - 30, CURRENT_DATE + 180, v.descr, v.code, true, v.lim, 0, v.min_order
FROM (VALUES
  ('Demo Sale Hè 2026', 10.0, 'Giảm 10% cho đơn từ 1 triệu', 'DEMO10', 100, 1000000),
  ('Demo Sale Cuối Năm 2026', 20.0, 'Giảm 20% cho đơn từ 3 triệu', 'DEMO20', 50, 3000000)
) AS v(name, pct, descr, code, lim, min_order)
WHERE NOT EXISTS (SELECT 1 FROM promotions p WHERE p.promotion_code = v.code);

-- demo guides
INSERT INTO tour_guides (tour_guide_name, tour_guide_email, tour_guide_phone, tour_guide_experience_years)
SELECT v.name, v.email, v.phone, v.exp
FROM (VALUES
  ('Nguyễn Minh Tuấn', 'minhtuan@example.com', '0908000001', 8),
  ('Lê Thị Lan Anh',   'lananh@example.com',   '0908000002', 6),
  ('Phạm Quốc Bảo',    'quocbao@example.com',  '0908000003', 12),
  ('Đỗ Hoàng Nam',     'hoangnam@example.com', '0908000004', 4)
) AS v(name, email, phone, exp)
WHERE NOT EXISTS (SELECT 1 FROM tour_guides tg WHERE tg.tour_guide_name = v.name);

-- demo accommodations
INSERT INTO accommodations (accommodation_name, location, rating, price_per_night, accommodation_type)
SELECT v.name, v.location, v.rating, v.price, v.type
FROM (VALUES
  ('Mường Thanh Luxury Nha Trang', 'Nha Trang', 4.5, 1800000, 'RESORT'),
  ('Novotel Đà Lạt',               'Đà Lạt',    4.3, 1650000, 'HOTEL'),
  ('Sunrise Hội An Resort',        'Hội An',    4.7, 2400000, 'RESORT'),
  ('Golden Bay Cần Thơ',           'Cần Thơ',   4.2, 1200000, 'HOTEL')
) AS v(name, location, rating, price, type)
WHERE NOT EXISTS (SELECT 1 FROM accommodations a WHERE a.accommodation_name = v.name);

-- demo destinations (real places, not Seed Destinations)
INSERT INTO tourist_destinations (destination_name, location, description, entry_fee)
SELECT v.name, v.location, v.description, v.fee
FROM (VALUES
  ('Vịnh Hạ Long',        'Quảng Ninh',     'Di sản thiên nhiên thế giới, hàng nghìn đảo đá vôi', 40000),
  ('Đỉnh Fansipan',       'Lào Cai',        'Nóc nhà Đông Dương cao 3143m, cáp treo SunWorld',    800000),
  ('Phố cổ Hội An',       'Quảng Nam',      'Phố cổ đèn lồng, di sản văn hóa thế giới',           120000),
  ('Bà Nà Hills',         'Đà Nẵng',        'Cầu Vàng, làng Pháp và khu vui chơi Bà Nà',          875000),
  ('Quần thể Tràng An',   'Ninh Bình',      'Danh thắng Tràng An, hang động và tháp Bái Đính',    250000),
  ('Đảo Ngọc Phú Quốc',   'Kiên Giang',     'Bãi Sao, Dinh Cậu và rừng nguyên sinh',              300000),
  ('Đồi chè Cầu Đất',     'Đà Lạt',         'Đồi chè Cầu Đất xanh mướt, bình minh trên đồi',      0),
  ('Chợ nổi Cái Răng',    'Cần Thơ',        'Chợ nổi trên sông Tiền, đặc sản miền Tây',           0),
  ('Bãi biển Mỹ Khê',     'Đà Nẵng',        'Bãi biển được Forbes bình chọn là đẹp nhất thế giới',0),
  ('Cố đô Huế',           'Thừa Thiên Huế', 'Đại Nội, lăng tẩm và chùa Thiên Mụ',                 200000)
) AS v(name, location, description, fee)
WHERE NOT EXISTS (SELECT 1 FROM tourist_destinations td WHERE td.destination_name = v.name);

-- demo trips (12 realistic catalogue entries)
INSERT INTO tours (tour_name, tour_description, tour_status, accommodation_id, tour_guide_id, promotion_id, tour_duration_days)
SELECT v.name, v.description, 'OPEN',
  (SELECT accommodation_id FROM accommodations WHERE accommodation_name = v.accommodation LIMIT 1),
  (SELECT tour_guide_id FROM tour_guides WHERE tour_guide_name = v.guide LIMIT 1),
  (SELECT promotion_id FROM promotions WHERE promotion_code = v.promo LIMIT 1),
  v.days
FROM (VALUES
  ('Đà Lạt Mộng Mơ 3N2Đ',       'Ngày 1: Xe đón TP.HCM - Đà Lạt, nhận phòng, dạo chợ đêm|Ngày 2: Đồi chè Cầu Đất, thung lũng Tình Yêu, đồi mộng mơ|Ngày 3: Trả phòng, về lại TP.HCM', 'Novotel Đà Lạt', 'Nguyễn Minh Tuấn', 'DEMO10', 3),
  ('Phú Quốc Ngọc Đảo 4N3Đ',    'Ngày 1: Đón tại Phú Quốc, nhận phòng|Ngày 2: Bãi Sao, Dinh Cậu, ngắm hoàng hôn Sunset|Ngày 3: Vinpearl Safari, Chợ đêm|Ngày 4: Trả phòng, ra sân bay', 'Novotel Đà Lạt', 'Phạm Quốc Bảo', NULL, 4),
  ('Fansipan Nóc Nhà Đông Dương 3N2Đ', 'Ngày 1: Đón tại Lào Cai, thị trấn Sa Pa|Ngày 2: Cáp treo Fansipan 3143m, chùa, ngắm toàn cảnh|Ngày 3: Thác Bạc, về Hà Nội', 'Mường Thanh Luxury Nha Trang', 'Phạm Quốc Bảo', NULL, 3),
  ('Hạ Long Di Sản 2N1Đ',       'Ngày 1: Xe đón Hà Nội, tàu ngắm vịnh Hạ Long, hang Sửng Sốt|Ngày 2: Chèo kayak Đảo Ti Tốp, về Hà Nội', 'Mường Thanh Luxury Nha Trang', 'Nguyễn Minh Tuấn', 'DEMO10', 2),
  ('Hội An - Đà Nẵng Cổ Kính 3N2Đ', 'Ngày 1: Đón tại Đà Nẵng, Sơn Trà, cầu Rồng|Ngày 2: Phố cổ Hội An, thả đèn hoa đăng|Ngày 3: Bảo tàng Đà Nẵng, về Hà Nội', 'Sunrise Hội An Resort', 'Lê Thị Lan Anh', 'DEMO20', 3),
  ('Huế Cố Đô 2N1Đ',            'Ngày 1: Đại Nội Huế, chùa Thiên Mụ|Ngày 2: Lăng Khải Định, lăng Tự Đức, về Hà Nội', 'Sunrise Hội An Resort', 'Đỗ Hoàng Nam', NULL, 2),
  ('Nha Trang Biển Xanh 4N3Đ',  'Ngày 1: Đón Nha Trang, nhận phòng|Ngày 2: Lặn san hô Hòn Mun, đảo Điệp Sơn|Ngày 3: Tháp Bà Ponagar, chợ đêm|Ngày 4: Trả phòng, về TP.HCM', 'Mường Thanh Luxury Nha Trang', 'Lê Thị Lan Anh', 'DEMO10', 4),
  ('Ninh Bình Tràng An 1N',     'Ngày 1: Tràng An, hang động, chùa Bái Đính, thuyền Tam Cốc', 'Novotel Đà Lạt', 'Đỗ Hoàng Nam', NULL, 1),
  ('Cần Thơ - Chợ Nổi Cái Răng 2N1Đ', 'Ngày 1: Xe đón TP.HCM, bến Ninh Kiều|Ngày 2: Chợ nổi Cái Răng sớm, vườn trái cây, về TP.HCM', 'Golden Bay Cần Thơ', 'Nguyễn Minh Tuấn', NULL, 2),
  ('Vũng Tàu - Long Sơn Cuối Tuần 1N', 'Ngày 1: Đón tại TP.HCM, Long Sơn, bãi Trước, chiếm ngưỡng hải đăng, về TP.HCM', 'Golden Bay Cần Thơ', 'Đỗ Hoàng Nam', NULL, 1),
  ('Đà Nẵng - Bà Nà Hills 2N1Đ','Ngày 1: Đón tại Đà Nẵng, Bảo tàng Điêu khắc|Ngày 2: Bà Nà Hills, Cầu Vàng, làng Pháp, về Hà Nội', 'Sunrise Hội An Resort', 'Lê Thị Lan Anh', 'DEMO20', 2),
  ('Quy Nhơn - Kỳ Co Eo Gió 3N2Đ', 'Ngày 1: Đón Quy Nhơn, Tịnh 1|Ngày 2: Kỳ Co, Eo Gió, lặn ngắm san hô|Ngày 3: Trả phòng, về Hà Nội', 'Mường Thanh Luxury Nha Trang', 'Phạm Quốc Bảo', NULL, 3)
) AS v(name, description, accommodation, guide, promo, days)
WHERE NOT EXISTS (SELECT 1 FROM tours t WHERE t.tour_name = v.name);

-- demo tour images (2 per tour, local assets)
INSERT INTO tour_images (image_url, tour_id)
SELECT v.url, t.tour_id
FROM (VALUES
  ('Đà Lạt Mộng Mơ 3N2Đ',       '/images/destination-sa-pa.jpg'),
  ('Đà Lạt Mộng Mơ 3N2Đ',       '/images/tour-sa-pa.jpg'),
  ('Phú Quốc Ngọc Đảo 4N3Đ',    '/images/tour-phu-quoc.jpg'),
  ('Phú Quốc Ngọc Đảo 4N3Đ',    '/images/cta-phu-quoc.jpg'),
  ('Fansipan Nóc Nhà Đông Dương 3N2Đ', '/images/tour-sa-pa.jpg'),
  ('Fansipan Nóc Nhà Đông Dương 3N2Đ', '/images/destination-sa-pa.jpg'),
  ('Hạ Long Di Sản 2N1Đ',       '/images/tour-lan-ha.jpg'),
  ('Hạ Long Di Sản 2N1Đ',       '/images/hero-lan-ha.jpg'),
  ('Hội An - Đà Nẵng Cổ Kính 3N2Đ', '/images/tour-hoi-an.jpg'),
  ('Hội An - Đà Nẵng Cổ Kính 3N2Đ', '/images/destination-hoi-an.jpg'),
  ('Huế Cố Đô 2N1Đ',            '/images/tour-hue.jpg'),
  ('Nha Trang Biển Xanh 4N3Đ',  '/images/destination-nha-trang.jpg'),
  ('Nha Trang Biển Xanh 4N3Đ',  '/images/hero-lan-ha.jpg'),
  ('Ninh Bình Tràng An 1N',     '/images/tour-ninh-binh.jpg'),
  ('Cần Thơ - Chợ Nổi Cái Răng 2N1Đ', '/images/story-coast.jpg'),
  ('Vũng Tàu - Long Sơn Cuối Tuần 1N', '/images/story-coast.jpg'),
  ('Đà Nẵng - Bà Nà Hills 2N1Đ','/images/tour-hoi-an.jpg'),
  ('Đà Nẵng - Bà Nà Hills 2N1Đ','/images/destination-hoi-an.jpg'),
  ('Quy Nhơn - Kỳ Co Eo Gió 3N2Đ', '/images/hero-lan-ha.jpg')
) AS v(name, url)
JOIN tours t ON t.tour_name = v.name
WHERE NOT EXISTS (SELECT 1 FROM tour_images ti WHERE ti.tour_id = t.tour_id AND ti.image_url = v.url);

-- demo tour destinations
INSERT INTO tour_destinations (tour_id, destination_id)
SELECT t.tour_id, d.destination_id
FROM (VALUES
  ('Đà Lạt Mộng Mơ 3N2Đ',       'Đồi chè Cầu Đất'),
  ('Phú Quốc Ngọc Đảo 4N3Đ',    'Đảo Ngọc Phú Quốc'),
  ('Fansipan Nóc Nhà Đông Dương 3N2Đ', 'Đỉnh Fansipan'),
  ('Hạ Long Di Sản 2N1Đ',       'Vịnh Hạ Long'),
  ('Hội An - Đà Nẵng Cổ Kính 3N2Đ', 'Phố cổ Hội An'),
  ('Hội An - Đà Nẵng Cổ Kính 3N2Đ', 'Bãi biển Mỹ Khê'),
  ('Huế Cố Đô 2N1Đ',            'Cố đô Huế'),
  ('Ninh Bình Tràng An 1N',     'Quần thể Tràng An'),
  ('Cần Thơ - Chợ Nổi Cái Răng 2N1Đ', 'Chợ nổi Cái Răng'),
  ('Đà Nẵng - Bà Nà Hills 2N1Đ','Bà Nà Hills'),
  ('Đà Nẵng - Bà Nà Hills 2N1Đ','Bãi biển Mỹ Khê')
) AS v(name, destination)
JOIN tours t ON t.tour_name = v.name
JOIN tourist_destinations d ON d.destination_name = v.destination
ON CONFLICT DO NOTHING;

-- demo tour vehicles
INSERT INTO tour_vehicles (tour_id, vehicle_id)
SELECT t.tour_id, v.vehicle_id
FROM (VALUES ('Đà Lạt Mộng Mơ 3N2Đ'), ('Phú Quốc Ngọc Đảo 4N3Đ'), ('Fansipan Nóc Nhà Đông Dương 3N2Đ'),
             ('Hạ Long Di Sản 2N1Đ'), ('Hội An - Đà Nẵng Cổ Kính 3N2Đ'), ('Huế Cố Đô 2N1Đ'),
             ('Nha Trang Biển Xanh 4N3Đ'), ('Ninh Bình Tràng An 1N'), ('Cần Thơ - Chợ Nổi Cái Răng 2N1Đ'),
             ('Vũng Tàu - Long Sơn Cuối Tuần 1N'), ('Đà Nẵng - Bà Nà Hills 2N1Đ'), ('Quy Nhơn - Kỳ Co Eo Gió 3N2Đ')) AS n(name)
JOIN tours t ON t.tour_name = n.name
JOIN travel_vehicles v ON v.vehicle_type = 'Bus' AND v.capacity >= 16
ON CONFLICT DO NOTHING;

-- demo departures: 2 future per trip + 1 past completed trip for Nha Trang
INSERT INTO tour_departures (tour_id, departure_start_date, departure_end_date, departure_capacity, departure_booked_slots, departure_price, departure_meeting_point, departure_status)
SELECT t.tour_id,
       NOW() + (v.offset_days || ' days')::interval,
       NOW() + (v.offset_days || ' days')::interval + ((t.tour_duration_days)::text || ' days')::interval,
       v.capacity, 0, v.price, 'DEMO ' || v.meeting, 'OPEN'
FROM tours t
JOIN (VALUES
  ('Đà Lạt Mộng Mơ 3N2Đ', 20, 2490000, 25, 'TP.HCM - 116 Bùi Thị Xuân, Q.1 (Đợt 1)'),
  ('Đà Lạt Mộng Mơ 3N2Đ', 52, 2590000, 25, 'TP.HCM - 116 Bùi Thị Xuân, Q.1 (Đợt 2)'),
  ('Phú Quốc Ngọc Đảo 4N3Đ', 18, 6990000, 30, 'TP.HCM - 116 Bùi Thị Xuân, Q.1 (Đợt 1)'),
  ('Phú Quốc Ngọc Đảo 4N3Đ', 49, 7290000, 30, 'Hà Nội - Duy Tân 2A, Q.Cầu Giấy (Đợt 2)'),
  ('Fansipan Nóc Nhà Đông Dương 3N2Đ', 22, 5990000, 20, 'Hà Nội - Duy Tân 2A, Q.Cầu Giấy (Đợt 1)'),
  ('Fansipan Nóc Nhà Đông Dương 3N2Đ', 55, 6290000, 20, 'Hà Nội - Duy Tân 2A, Q.Cầu Giấy (Đợt 2)'),
  ('Hạ Long Di Sản 2N1Đ', 15, 3290000, 35, 'Hà Nội - Duy Tân 2A, Q.Cầu Giấy (Đợt 1)'),
  ('Hạ Long Di Sản 2N1Đ', 45, 3490000, 35, 'Hà Nội - Duy Tân 2A, Q.Cầu Giấy (Đợt 2)'),
  ('Hội An - Đà Nẵng Cổ Kính 3N2Đ', 30, 5490000, 25, 'TP.HCM - 116 Bùi Thị Xuân, Q.1 (Đợt 1)'),
  ('Hội An - Đà Nẵng Cổ Kính 3N2Đ', 62, 5690000, 25, 'Hà Nội - Duy Tân 2A, Q.Cầu Giấy (Đợt 2)'),
  ('Huế Cố Đô 2N1Đ', 19, 2290000, 30, 'Hà Nội - Duy Tân 2A, Q.Cầu Giấy (Đợt 1)'),
  ('Huế Cố Đô 2N1Đ', 50, 2390000, 30, 'Hà Nội - Duy Tân 2A, Q.Cầu Giấy (Đợt 2)'),
  ('Nha Trang Biển Xanh 4N3Đ', 21, 6490000, 30, 'TP.HCM - 116 Bùi Thị Xuân, Q.1 (Đợt 1)'),
  ('Nha Trang Biển Xanh 4N3Đ', 54, 6790000, 30, 'TP.HCM - 116 Bùi Thị Xuân, Q.1 (Đợt 2)'),
  ('Ninh Bình Tràng An 1N', 12, 1290000, 45, 'Hà Nội - Duy Tân 2A, Q.Cầu Giấy (Đợt 1)'),
  ('Ninh Bình Tràng An 1N', 40, 1390000, 45, 'Hà Nội - Duy Tân 2A, Q.Cầu Giấy (Đợt 2)'),
  ('Cần Thơ - Chợ Nổi Cái Răng 2N1Đ', 23, 2490000, 30, 'TP.HCM - 116 Bùi Thị Xuân, Q.1 (Đợt 1)'),
  ('Cần Thơ - Chợ Nổi Cái Răng 2N1Đ', 59, 2490000, 30, 'TP.HCM - 116 Bùi Thị Xuân, Q.1 (Đợt 2)'),
  ('Vũng Tàu - Long Sơn Cuối Tuần 1N', 14, 890000, 40, 'TP.HCM - 116 Bùi Thị Xuân, Q.1 (Đợt 1)'),
  ('Vũng Tàu - Long Sơn Cuối Tuần 1N', 42, 990000, 40, 'TP.HCM - 116 Bùi Thị Xuân, Q.1 (Đợt 2)'),
  ('Đà Nẵng - Bà Nà Hills 2N1Đ', 26, 3790000, 25, 'Hà Nội - Duy Tân 2A, Q.Cầu Giấy (Đợt 1)'),
  ('Đà Nẵng - Bà Nà Hills 2N1Đ', 58, 3990000, 25, 'Đà Nẵng - Sân bay Đà Nẵng, Ga đi (Đợt 2)'),
  ('Quy Nhơn - Kỳ Co Eo Gió 3N2Đ', 27, 4290000, 25, 'Hà Nội - Duy Tân 2A, Q.Cầu Giấy (Đợt 1)'),
  ('Quy Nhơn - Kỳ Co Eo Gió 3N2Đ', 59, 4590000, 25, 'Hà Nội - Duy Tân 2A, Q.Cầu Giấy (Đợt 2)')
) AS v(name, offset_days, price, capacity, meeting) ON t.tour_name = v.name
WHERE NOT EXISTS (SELECT 1 FROM tour_departures d WHERE d.departure_meeting_point = 'DEMO ' || v.meeting);

-- two past, already-completed departures (host the COMPLETED demo bookings)
INSERT INTO tour_departures (tour_id, departure_start_date, departure_end_date, departure_capacity, departure_booked_slots, departure_price, departure_meeting_point, departure_status)
SELECT t.tour_id, v.start_at, v.end_at, 30, 0, v.price, 'DEMO ' || v.meeting, 'CLOSED'
FROM (VALUES
  ('Nha Trang Biển Xanh 4N3Đ', NOW() - interval '20 days', NOW() - interval '16 days', 6290000, 'TP.HCM - 116 Bùi Thị Xuân, Q.1 (Đợt Quá Khứ)'),
  ('Cần Thơ - Chợ Nổi Cái Răng 2N1Đ', NOW() - interval '50 days', NOW() - interval '49 days', 2290000, 'TP.HCM - 116 Bùi Thị Xuân, Q.1 (Đợt Quá Khứ)')
) AS v(name, start_at, end_at, price, meeting)
JOIN tours t ON t.tour_name = v.name
WHERE NOT EXISTS (SELECT 1 FROM tour_departures d WHERE d.departure_meeting_point = 'DEMO ' || v.meeting);

-- demo bookings (mixed statuses) for the demo accounts
INSERT INTO bookings (booking_code, account_id, departure_id, booking_guest_count, booking_unit_price, booking_subtotal, booking_discount_amount, booking_total_amount, booking_status, booking_note, booking_created_at, promotion_id)
SELECT v.code,
       (SELECT account_id FROM accounts WHERE username = v.username),
       d.departure_id,
       v.guests,
       d.departure_price,
       d.departure_price * v.guests,
       CASE WHEN v.promo IS NULL THEN 0
            ELSE ROUND(d.departure_price * v.guests * (SELECT discount_percentage FROM promotions WHERE promotion_code = v.promo) / 100, 0) END,
       d.departure_price * v.guests
         - CASE WHEN v.promo IS NULL THEN 0
                ELSE ROUND(d.departure_price * v.guests * (SELECT discount_percentage FROM promotions WHERE promotion_code = v.promo) / 100, 0) END,
       v.status,
       v.note,
       NOW() - (v.days_ago || ' days')::interval,
       (SELECT promotion_id FROM promotions WHERE promotion_code = v.promo)
FROM (VALUES
  ('BK-DEMO-0001', 'demo_user1', 'Đà Lạt Mộng Mơ 3N2Đ', 0, 2, 'PENDING',   'DEMO10', 'Liên hệ sớm để giữ chỗ - 0909111001',        3),
  ('BK-DEMO-0002', 'demo_user2', 'Hạ Long Di Sản 2N1Đ', 0, 3, 'PAID',      NULL,     'Liên hệ: 0909111002',                       5),
  ('BK-DEMO-0003', 'demo_user1', 'Phú Quốc Ngọc Đảo 4N3Đ', 0, 2, 'PAID',   'DEMO20', 'Liên hệ: 0909111001',                       8),
  ('BK-DEMO-0004', 'demo_user3', 'Hội An - Đà Nẵng Cổ Kính 3N2Đ', 0, 1, 'CONFIRMED', NULL, 'Liên hệ: 0909111003',                   12),
  ('BK-DEMO-0005', 'demo_user2', 'Ninh Bình Tràng An 1N', 0, 2, 'CONFIRMED', 'DEMO10', 'Liên hệ: 0909111002',                       15),
  ('BK-DEMO-0006', 'demo_user3', 'Cần Thơ - Chợ Nổi Cái Răng 2N1Đ', 0, 2, 'COMPLETED', NULL, 'Liên hệ: 0909111003',                   55),
  ('BK-DEMO-0007', 'demo_user1', 'Nha Trang Biển Xanh 4N3Đ', 0, 2, 'COMPLETED', NULL, 'Liên hệ: 0909111001',                        40),
  ('BK-DEMO-0008', 'demo_user2', 'Fansipan Nóc Nhà Đông Dương 3N2Đ', 0, 1, 'CANCELLED', NULL, 'Hủy do đổi lịch công tác',             10),
  ('BK-DEMO-0009', 'demo_user3', 'Vũng Tàu - Long Sơn Cuối Tuần 1N', 0, 2, 'CANCELLED', NULL, 'Hủy do thời tiết xấu',                20),
  ('BK-DEMO-0010', 'demo_user1', 'Đà Nẵng - Bà Nà Hills 2N1Đ', 0, 2, 'PAID', 'DEMO20', 'Liên hệ: 0909111001',                         6),
  ('BK-DEMO-0011', 'demo_user2', 'Huế Cố Đô 2N1Đ', 0, 1, 'PENDING',        NULL,     'Liên hệ: 0909111002',                         1),
  ('BK-DEMO-0012', 'demo_user3', 'Quy Nhơn - Kỳ Co Eo Gió 3N2Đ', 0, 2, 'CONFIRMED', 'DEMO10', 'Liên hệ: 0909111003',                  18),
  ('BK-DEMO-0013', 'demo_user1', 'Ninh Bình Tràng An 1N', 0, 1, 'PAID',     NULL,     'Liên hệ: 0909111001',                         7),
  ('BK-DEMO-0014', 'demo_user2', 'Cần Thơ - Chợ Nổi Cái Răng 2N1Đ', 0, 3, 'COMPLETED', NULL, 'Liên hệ: 0909111002',                60),
  ('BK-DEMO-0015', 'demo_user3', 'Hạ Long Di Sản 2N1Đ', 1, 2, 'PENDING',   'DEMO10', 'Liên hệ: 0909111003',                         2)
) AS v(code, username, tour_name, dep_ord, guests, status, promo, note, days_ago)
JOIN tours t ON t.tour_name = v.tour_name
JOIN LATERAL (
  SELECT departure_id, departure_price
  FROM tour_departures
  WHERE tour_id = t.tour_id
  ORDER BY departure_start_date
  OFFSET v.dep_ord LIMIT 1
) d ON true
WHERE NOT EXISTS (SELECT 1 FROM bookings b WHERE b.booking_code = v.code);

-- demo payments (SUCCESS for paid bookings, PENDING for pending ones)
INSERT INTO payments (booking_id, payment_amount, payment_method, payment_provider_txn_id, payment_status, payment_paid_at, payment_created_at)
SELECT b.booking_id,
       b.booking_total_amount,
       v.method,
       'TXN-DEMO-' || split_part(v.code, '-', 3),
       'SUCCESS',
       b.booking_created_at + interval '2 hours',
       b.booking_created_at + interval '2 hours'
FROM bookings b
JOIN (VALUES
  ('BK-DEMO-0002', 'CARD'),
  ('BK-DEMO-0003', 'VNPAY'),
  ('BK-DEMO-0004', 'MOMO'),
  ('BK-DEMO-0005', 'CASH'),
  ('BK-DEMO-0006', 'VNPAY'),
  ('BK-DEMO-0007', 'MOMO'),
  ('BK-DEMO-0008', 'CARD'),
  ('BK-DEMO-0009', 'MOMO'),
  ('BK-DEMO-0010', 'CARD'),
  ('BK-DEMO-0012', 'MOMO'),
  ('BK-DEMO-0013', 'CASH'),
  ('BK-DEMO-0014', 'VNPAY')
) AS v(code, method) ON v.code = b.booking_code
WHERE NOT EXISTS (SELECT 1 FROM payments p WHERE p.booking_id = b.booking_id);

INSERT INTO payments (booking_id, payment_amount, payment_method, payment_provider_txn_id, payment_status, payment_paid_at, payment_created_at)
SELECT b.booking_id, b.booking_total_amount, v.method, NULL, 'PENDING', NULL, b.booking_created_at + interval '2 hours'
FROM bookings b
JOIN (VALUES ('BK-DEMO-0001', 'CARD'), ('BK-DEMO-0011', 'VNPAY'), ('BK-DEMO-0015', 'MOMO')) AS v(code, method) ON v.code = b.booking_code
WHERE NOT EXISTS (SELECT 1 FROM payments p WHERE p.booking_id = b.booking_id);

-- demo invoices: PAID for paid bookings, UNPAID for pending
INSERT INTO invoices (status, discount_amount, tax_amount, service_fee, total_amount, payment_method, customer_name, customer_phone, customer_email, booking_id)
SELECT
  CASE WHEN b.booking_status IN ('PAID', 'CONFIRMED', 'COMPLETED') THEN 'PAID' ELSE 'UNPAID' END,
  b.booking_discount_amount, 0, 0, b.booking_total_amount,
  (SELECT p.payment_method FROM payments p WHERE p.booking_id = b.booking_id LIMIT 1),
  (SELECT CASE av.username WHEN 'demo_user1' THEN 'Nguyễn Văn An' WHEN 'demo_user2' THEN 'Trần Thị Bình' WHEN 'demo_user3' THEN 'Lê Văn Cường' ELSE 'Demo Khách' END
   FROM accounts av WHERE av.account_id = b.account_id),
  (SELECT CASE av.username WHEN 'demo_user1' THEN '0909111001' WHEN 'demo_user2' THEN '0909111002' WHEN 'demo_user3' THEN '0909111003' ELSE NULL END
   FROM accounts av WHERE av.account_id = b.account_id),
  (SELECT av.account_email FROM accounts av WHERE av.account_id = b.account_id),
  b.booking_id
FROM bookings b
WHERE b.booking_code LIKE 'BK-DEMO-%'
  AND NOT EXISTS (SELECT 1 FROM invoices i WHERE i.booking_id = b.booking_id);

-- demo ratings for the three COMPLETED bookings
INSERT INTO tour_ratings (tour_id, account_id, booking_id, rating_value, rating_comment, rating_status, rating_created_at)
SELECT t.tour_id, b.account_id, b.booking_id, v.rating, v.comment, 'APPROVED', NOW() - (v.days_ago || ' days')::interval
FROM (VALUES
  ('BK-DEMO-0006', 5, 'Tour miền Tây dễ thương, cô hướng dẫn viên nhiệt tình, đồ ăn ngon!', 47),
  ('BK-DEMO-0007', 4, 'Biển đẹp, lịch trình hợp lý. Hơi đông người vào cuối tuần nhưng vẫn rất đáng tiền.', 13),
  ('BK-DEMO-0014', 5, 'Chợ nổi Cái Răng trải nghiệm tuyệt vời, sẽ quay lại lần sau cùng gia đình.', 47)
) AS v(code, rating, comment, days_ago)
JOIN bookings b ON b.booking_code = v.code
JOIN tour_departures d ON d.departure_id = b.departure_id
JOIN tours t ON t.tour_id = d.tour_id
WHERE NOT EXISTS (SELECT 1 FROM tour_ratings r WHERE r.booking_id = b.booking_id);

-- one traveler row per seat on the demo bookings
INSERT INTO travelers (booking_id, traveler_name, traveler_gender, traveler_id_document, traveler_phone, traveler_email)
SELECT b.booking_id,
       'Khách Demo ' || split_part(b.booking_code, '-', 3) || '-' || g,
       (ARRAY['MALE', 'FEMALE'])[1 + ((g + length(b.booking_code)) % 2)],
       'IDDEMO' || split_part(b.booking_code, '-', 3) || g,
       NULL,
       NULL
FROM bookings b
CROSS JOIN LATERAL generate_series(1, b.booking_guest_count) AS g
WHERE b.booking_code LIKE 'BK-DEMO-%'
  AND NOT EXISTS (SELECT 1 FROM travelers t WHERE t.booking_id = b.booking_id);

-- sync seat counters for the demo departures (non-cancelled demo bookings only)
UPDATE tour_departures d
SET departure_booked_slots = LEAST(d.departure_capacity, agg.guests)
FROM (
  SELECT departure_id, SUM(booking_guest_count) AS guests
  FROM bookings
  WHERE booking_code LIKE 'BK-DEMO-%' AND booking_status <> 'CANCELLED'
  GROUP BY departure_id
) agg
WHERE d.departure_id = agg.departure_id;

COMMIT;

-- ==== REALISTIC SEED TOUR REPLACEMENT (idempotent) ====
-- Replaces the 50 fake seed tours and their linked fake rows in place.
-- Keys updates by old fake names; later statements key by the new tour names.
-- Idempotent: safe to run again on an already-converted database.

BEGIN;

-- accommodations: 50 real regional properties
UPDATE accommodations AS a
SET accommodation_name = v.name, location = v.location, rating = v.rating,
    price_per_night = v.price, accommodation_type = v.type
FROM (VALUES
  (1, 'Hạ Long Plaza Hotel', 'Hạ Long', 4.3, 1450000, 'HOTEL'),
  (2, 'Lan Hạ Boutique Resort', 'Hải Phòng', 4.6, 2200000, 'RESORT'),
  (3, 'Cát Bà Eco Homestay', 'Cát Bà', 4.1, 850000, 'HOMESTAY'),
  (4, 'Tràng An Riverside Homestay', 'Ninh Bình', 4.4, 950000, 'HOMESTAY'),
  (5, 'Sa Pa View Resort', 'Sa Pa', 4.7, 2500000, 'RESORT'),
  (6, 'Tả Van Mountain Homestay', 'Tả Van', 4.2, 780000, 'HOMESTAY'),
  (7, 'Đồng Văn Old Town Hotel', 'Hà Giang', 4, 900000, 'HOTEL'),
  (8, 'Mã Pí Lèng View Homestay', 'Hà Giang', 4.3, 820000, 'HOMESTAY'),
  (9, 'Mộc Châu Tea Hill Resort', 'Mộc Châu', 4.5, 1800000, 'RESORT'),
  (10, 'Mù Cang Chải View Homestay', 'Yên Bái', 4.2, 750000, 'HOMESTAY'),
  (11, 'Ba Bể Lake Resort', 'Bắc Kạn', 4.4, 1600000, 'RESORT'),
  (12, 'Hà Nội Old Quarter Hotel', 'Hà Nội', 4.5, 1900000, 'HOTEL'),
  (13, 'Hội An Riverside Boutique', 'Hội An', 4.6, 2100000, 'HOTEL'),
  (14, 'Đà Nẵng Bay Hotel', 'Đà Nẵng', 4.4, 1750000, 'HOTEL'),
  (15, 'Cù Lao Chàm Eco Homestay', 'Hội An', 4.1, 950000, 'HOMESTAY'),
  (16, 'Huế Heritage Hotel', 'Huế', 4.3, 1300000, 'HOTEL'),
  (17, 'Phong Nha Forest Lodge', 'Quảng Bình', 4.4, 1200000, 'RESORT'),
  (18, 'Phong Nha Cave Resort', 'Quảng Bình', 4.2, 1350000, 'RESORT'),
  (19, 'Quy Nhơn Seaside Hotel', 'Quy Nhơn', 4.5, 1650000, 'HOTEL'),
  (20, 'Phú Yên Sunrise Hotel', 'Tuy Hòa', 4.1, 1050000, 'HOTEL'),
  (21, 'Lý Sơn Sea Homestay', 'Lý Sơn', 4, 720000, 'HOMESTAY'),
  (22, 'Nha Trang Coral Resort', 'Nha Trang', 4.7, 2600000, 'RESORT'),
  (23, 'Nha Trang City Hotel', 'Nha Trang', 4.3, 1500000, 'HOTEL'),
  (24, 'Vĩnh Hy Bay Resort', 'Ninh Thuận', 4.4, 1700000, 'RESORT'),
  (25, 'Đà Lạt Pine Hotel', 'Đà Lạt', 4.5, 1550000, 'HOTEL'),
  (26, 'Tà Đùng Lake Homestay', 'Đắk Nông', 4, 800000, 'HOMESTAY'),
  (27, 'Lak Lake Bungalow', 'Đắk Lắk', 4.2, 980000, 'RESORT'),
  (28, 'Pleiku Lake View Hotel', 'Pleiku', 4.1, 1100000, 'HOTEL'),
  (29, 'Măng Đen Eco Lodge', 'Kon Tum', 4.3, 1200000, 'RESORT'),
  (30, 'Mũi Né Beach Resort', 'Phan Thiết', 4.4, 1850000, 'RESORT'),
  (31, 'Phú Quốc Bãi Sao Resort', 'Phú Quốc', 4.8, 3200000, 'RESORT'),
  (32, 'Phú Quốc Sunset Hotel', 'Phú Quốc', 4.6, 2800000, 'HOTEL'),
  (33, 'Côn Đảo Turtle Resort', 'Côn Đảo', 4.7, 3400000, 'RESORT'),
  (34, 'Vũng Tàu Ocean Hotel', 'Vũng Tàu', 4.2, 1400000, 'HOTEL'),
  (35, 'Cần Giờ Mangrove Homestay', 'TP.HCM', 4, 650000, 'HOMESTAY'),
  (36, 'Tây Ninh Sunset Hotel', 'Tây Ninh', 4.1, 950000, 'HOTEL'),
  (37, 'Bến Tre Coconut Homestay', 'Bến Tre', 4.2, 780000, 'HOMESTAY'),
  (38, 'Cần Thơ Riverside Hotel', 'Cần Thơ', 4.4, 1250000, 'HOTEL'),
  (39, 'Châu Đốc Mekong Hotel', 'An Giang', 4, 980000, 'HOTEL'),
  (40, 'Tràm Chim Eco Homestay', 'Đồng Tháp', 3.9, 620000, 'HOMESTAY'),
  (41, 'Cà Mau Đất Mũi Homestay', 'Cà Mau', 3.8, 580000, 'HOMESTAY'),
  (42, 'Bạc Liêu Heritage Hotel', 'Bạc Liêu', 4, 890000, 'HOTEL'),
  (43, 'Bình Hưng Beach Resort', 'Bình Thuận', 4.1, 1200000, 'RESORT'),
  (44, 'Cát Tiên Forest Lodge', 'Đồng Nai', 4.2, 1050000, 'RESORT'),
  (45, 'Trị An Lake Homestay', 'Đồng Nai', 4, 700000, 'HOMESTAY'),
  (46, 'Bình Ba Island Homestay', 'Nha Trang', 4.1, 850000, 'HOMESTAY'),
  (47, 'Hội An Garden Homestay', 'Hội An', 4.4, 920000, 'HOMESTAY'),
  (48, 'Lăng Cô Bay Resort', 'Huế', 4.5, 1950000, 'RESORT'),
  (49, 'Đà Nẵng Sơn Trà Boutique', 'Đà Nẵng', 4.6, 2100000, 'HOTEL'),
  (50, 'Cầu Đất Tea Hill Homestay', 'Đà Lạt', 4.3, 790000, 'HOMESTAY')
) AS v(g, name, location, rating, price, type)
WHERE a.accommodation_name = 'Seed Accommodation ' || v.g;

-- tour_guides: 50 Vietnamese guides
UPDATE tour_guides AS tg
SET tour_guide_name = v.name, tour_guide_email = v.email,
    tour_guide_phone = v.phone, tour_guide_experience_years = v.exp
FROM (VALUES
  (1, 'Nguyễn Văn Hùng', 'hungnv@example.com', '0912100001', 12),
  (2, 'Trần Thị Mai', 'maitt@example.com', '0912100002', 9),
  (3, 'Lê Văn Đức', 'ducdv@example.com', '0912100003', 15),
  (4, 'Phạm Thị Ngọc', 'ngocpt@example.com', '0912100004', 7),
  (5, 'Hoàng Văn Long', 'longhv@example.com', '0912100005', 18),
  (6, 'Đặng Thị Hoa', 'hoadd@example.com', '0912100006', 6),
  (7, 'Bùi Văn Tiến', 'tiendbv@example.com', '0912100007', 11),
  (8, 'Ngô Thị Ly', 'lyngo@example.com', '0912100008', 8),
  (9, 'Dương Văn Khoa', 'khoadv@example.com', '0912100009', 13),
  (10, 'Vũ Thị Hạnh', 'hanhvt@example.com', '0912100010', 5),
  (11, 'Đỗ Văn Minh', 'minhdv@example.com', '0912100011', 16),
  (12, 'Trịnh Thị Thu', 'thutt@example.com', '0912100012', 10),
  (13, 'Hồ Văn Phúc', 'phuchv@example.com', '0912100013', 14),
  (14, 'Nguyễn Thị Duyên', 'duyennt@example.com', '0912100014', 4),
  (15, 'Cao Văn Đạt', 'datcv@example.com', '0912100015', 9),
  (16, 'Lê Thị Kim', 'kimlt@example.com', '0912100016', 12),
  (17, 'Phan Văn Cường', 'cuongpv@example.com', '0912100017', 17),
  (18, 'Đinh Thị Oanh', 'oanhdt@example.com', '0912100018', 6),
  (19, 'Lâm Văn Tài', 'tailv@example.com', '0912100019', 8),
  (20, 'Trần Thị Cẩm', 'camtt@example.com', '0912100020', 11),
  (21, 'Nguyễn Văn Sơn', 'sonnv@example.com', '0912100021', 13),
  (22, 'Hồ Thị Hồng', 'honght@example.com', '0912100022', 15),
  (23, 'Văn Văn Toàn', 'toanvv@example.com', '0912100023', 7),
  (24, 'Đoàn Thị Liên', 'liendt@example.com', '0912100024', 5),
  (25, 'Lý Văn Hải', 'hailev@example.com', '0912100025', 19),
  (26, 'Trần Thị Xuân', 'xuannt@example.com', '0912100026', 10),
  (27, 'Nguyễn Văn Hòa', 'hoanv@example.com', '0912100027', 12),
  (28, 'Vũ Thị Mỹ', 'myvt@example.com', '0912100028', 8),
  (29, 'Đặng Văn Hùng', 'hungdv@example.com', '0912100029', 14),
  (30, 'Bùi Thị Nga', 'ngabt@example.com', '0912100030', 6),
  (31, 'Phạm Văn Nam', 'namvp@example.com', '0912100031', 16),
  (32, 'Ngô Thị Trang', 'trangngo@example.com', '0912100032', 9),
  (33, 'Dương Văn Hiếu', 'hieudv@example.com', '0912100033', 11),
  (34, 'Lê Thị Phương', 'phuonglt@example.com', '0912100034', 13),
  (35, 'Đỗ Văn Khánh', 'khanhdd@example.com', '0912100035', 18),
  (36, 'Hoàng Thị Vân', 'vanht@example.com', '0912100036', 7),
  (37, 'Trịnh Văn Bình', 'binhtv@example.com', '0912100037', 12),
  (38, 'Nguyễn Thị Ánh', 'anhnt@example.com', '0912100038', 5),
  (39, 'Cao Văn Lợi', 'loicv@example.com', '0912100039', 15),
  (40, 'Đinh Thị Bé', 'bedt@example.com', '0912100040', 4),
  (41, 'Phan Văn Hòa', 'hoapv@example.com', '0912100041', 20),
  (42, 'Lâm Thị Hương', 'huonglt@example.com', '0912100042', 8),
  (43, 'Trần Văn Phát', 'phattv@example.com', '0912100043', 10),
  (44, 'Lê Văn Thắng', 'thanglv@example.com', '0912100044', 14),
  (45, 'Hồ Thị Nhung', 'nhunght@example.com', '0912100045', 6),
  (46, 'Vũ Văn Dũng', 'dungvv@example.com', '0912100046', 11),
  (47, 'Nguyễn Thị Ngọc Lan', 'ngoclannt@example.com', '0912100047', 9),
  (48, 'Đặng Văn Phi', 'phidv@example.com', '0912100048', 13),
  (49, 'Bùi Thị Sen', 'senbt@example.com', '0912100049', 7),
  (50, 'Trần Văn Khôi', 'khoitv@example.com', '0912100050', 17)
) AS v(g, name, email, phone, exp)
WHERE tg.tour_guide_name = 'Seed Guide ' || v.g;

-- tourist_destinations: 50 real places
UPDATE tourist_destinations AS td
SET destination_name = v.name, location = v.location,
    description = v.descr, entry_fee = v.fee
FROM (VALUES
  (1, 'Hang Sửng Sốt', 'Quảng Ninh', 'Hang đá vôi lớn nhất vịnh Hạ Long, máng trời và nhũ đá tự nhiên', 40000),
  (2, 'Vịnh Lan Hạ', 'Hải Phòng', 'Vịnh biển yên bình với hàng trăm đảo đá vôi và làng chài Vạn Hòa', 50000),
  (3, 'Đảo Cát Bà', 'Hải Phòng', 'Đảo lớn nhất quần đảo Cát Bà, rừng nguyên sinh và bãi tắm Cát Cò', 0),
  (4, 'Chùa Bái Đính', 'Ninh Bình', 'Khu chùa Phật giáo lớn với tượng Phật bằng đồng và tháp Bảo Nghĩa', 100000),
  (5, 'Thị trấn Sa Pa', 'Lào Cai', 'Thị trấn miền núi cao 1600m, ruộng bậc thang và chợ người H''mông', 0),
  (6, 'Thung lũng Tả Van', 'Lào Cai', 'Thung lũng Mường Hoa với bản Tả Van, ruộng bậc thang và suối vàng', 0),
  (7, 'Phố cổ Đồng Văn', 'Hà Giang', 'Phố cổ đầu thế kỷ XX với nhà cổ, chợ phiên và văn hóa người Mông', 0),
  (8, 'Đèo Mã Pí Lèng', 'Hà Giang', 'Đèo đỉnh cao 1200m nhìn xuống sông Nho Quế xanh ngắt', 0),
  (9, 'Đồi chè Mộc Châu', 'Sơn La', 'Những đồi chè xanh mướt, đồi mận và thác Đải Yên mát lịm', 0),
  (10, 'Ruộng bậc thang Mù Cang Chải', 'Yên Bái', 'Ruộng bậc thang chạy từ chân đèo Khau Phạ lên lưng chừng trời', 0),
  (11, 'Hồ Ba Bể', 'Bắc Kạn', 'Hồ nước ngọt lớn nhất Việt Nam giữa rừng nguyên sinh, hang Pắc Bó', 40000),
  (12, 'Thác Bản Giốc', 'Cao Bằng', 'Thác nước đẹp nhất Việt Nam trên dòng Quây Sơn giữa biên giới Việt - Trung', 40000),
  (13, 'Hồ Hoàn Kiếm', 'Hà Nội', 'Biểu tượng của Thủ đô với tháp Rùa, chùa Trấn Quốc và phố đi bộ', 0),
  (14, 'Chùa Cầu Hội An', 'Quảng Nam', 'Chùa cổ hơn 400 năm bắc qua sông Hoài, biểu tượng của phố cổ', 35000),
  (15, 'Bán đảo Sơn Trà', 'Đà Nẵng', 'Mũi đất ba mặt giáp biển, chùa Linh Ứng và khỉ tự nhiên', 0),
  (16, 'Đảo Cù Lao Chàm', 'Quảng Nam', 'Cụm đảo nguyên sơ với san hô, làng chài và bãi tắm Bim', 30000),
  (17, 'Đại Nội Huế', 'Thừa Thiên Huế', 'Khu cung điện triều Nguyễn với Ngọ Môn, Điện Thái Hòa và Thế Miếu', 200000),
  (18, 'Hang Phong Nha', 'Quảng Bình', 'Hang động tuyệt đẹp trên sông Son, nhũ đá và thạch nhũ hàng triệu năm', 150000),
  (19, 'Hang Thiên Đường', 'Quảng Bình', 'Hang khô lớn nhất châu Á với hệ thống nhũ đá trắng như tuyết', 250000),
  (20, 'Kỳ Co - Eo Gió', 'Bình Định', 'Bãi biển xanh ngọc và eo gió Quy Nhơn, đá bàn Cù Hòa', 0),
  (21, 'Gành Đá Đĩa', 'Phú Yên', 'Vách đá bazan xếp chồng như những cột đĩa khổng lồ ven biển', 0),
  (22, 'Đảo Lý Sơn', 'Quảng Ngãi', 'Đảo núi lửa giữa biển Đông, chùa Hang, đỉnh Thới Lới và ruộng tỏi', 0),
  (23, 'Hòn Mun', 'Khánh Hòa', 'Đảo san hô đầu tiên của Việt Nam, lặn biển ngắm rạn san hô đa sắc', 30000),
  (24, 'Vinpearl Land Nha Trang', 'Khánh Hòa', 'Khu vui chơi giải trí trên đảo Hòn Tre với công viên nước và thủy cung', 0),
  (25, 'Vịnh Vĩnh Hy', 'Ninh Thuận', 'Vịnh biển xanh ngắt giữa rừng núi, bãi Bà Giàn và tháp Cham cổ', 0),
  (26, 'Hồ Tuyền Lâm', 'Đà Lạt', 'Hồ nhân tạo giữa rừng thông, đồi hoa và bến thuyền thơ mộng', 0),
  (27, 'Hồ Tà Đùng', 'Đắk Nông', 'Hồ lớn giữa cao nguyên, đỉnh Đồi Mây nhìn xuống mặt nước xanh', 0),
  (28, 'Hồ Lak', 'Đắk Lắk', 'Hồ nước ngọt giữa cao nguyên, làng Ê Đê và thuyền rồng truyền thống', 0),
  (29, 'Biển Hồ Pleiku', 'Gia Lai', 'Hồ nước núi lửa trên cao nguyên, sắc nước xanh ngắt quanh năm', 0),
  (30, 'Măng Đen', 'Kon Tum', 'Khu nghỉ dưỡng cao nguyên với rừng thông, hồ nhỏ và thác K50', 0),
  (31, 'Bãi Sao Phú Quốc', 'Kiên Giang', 'Bãi biển cát trắng mịn, nước xanh trong veo và hàng dừa nghiêng', 0),
  (32, 'Đảo Hòn Thơm', 'Kiên Giang', 'Đảo trên vịnh Phú Quốc, cáp treo vượt biển và công viên giải trí', 0),
  (33, 'Vịnh Côn Đảo', 'Bà Rịa - Vũng Tàu', 'Vịnh biển nguyên sơ với san hô, rùa biển và đảo Bảy Cạnh', 20000),
  (34, 'Bãi Trước Vũng Tàu', 'Bà Rịa - Vũng Tàu', 'Bãi tắm trung tâm thành phố, tượng Chúa Kitô và bán đảo Nhỏ', 0),
  (35, 'Rừng ngập mặn Cần Giờ', 'TP.HCM', 'Khu dự trữ sinh quyển với tàu dọc sông và bãi biển rừng ngập mặn', 0),
  (36, 'Núi Bà Đen', 'Tây Ninh', 'Núi thiêng cao 986m với chùa Bà, cáp treo và suối đá mát', 0),
  (37, 'Vườn dừa Bến Tre', 'Bến Tre', 'Vườn dừa ven sông Tiền, chèo xuồng dọc kênh và thưởng thức kẹo dừa', 0),
  (38, 'Bến Ninh Kiều', 'Cần Thơ', 'Bến sông Hậu giữa lòng thành phố, thuyền dạo và chợ đêm Phan Đình Phùng', 0),
  (39, 'Chợ Châu Đốc', 'An Giang', 'Chợ truyền thống sầm uất, miếu Bà Chúa Xứ và đặc sản cá linh', 0),
  (40, 'Tràm Chim', 'Đồng Tháp', 'Vườn quốc gia tràm chim, xuồng dọc đồng nước nổi mùa lũ', 40000),
  (41, 'Mũi Cà Mau', 'Cà Mau', 'Điểm cực nam Tổ quốc, cột mốc GPS và rừng đước ven biển Tây', 0),
  (42, 'Nhà hát Bạc Liêu', 'Bạc Liêu', 'Công trình kiến trúc cổ âm hưởng châu Âu, biểu tượng âm nhạc Bạc Liêu', 0),
  (43, 'Biển Bình Hưng', 'Bình Thuận', 'Bãi biển hoang sơ với cát trắng, sóng nhẹ và bình minh rực rỡ', 0),
  (44, 'Vườn quốc gia Nam Cát Tiên', 'Đồng Nai', 'Rừng mưa nhiệt đới với khỉ, voọc và tháp chuông cổ Cát Tiên', 60000),
  (45, 'Hồ Trị An', 'Đồng Nai', 'Hồ nước lớn trên sông Đồng Nai, đảo nhỏ và mặt nước yên bình', 0),
  (46, 'Đảo Bình Ba', 'Khánh Hòa', 'Đảo nhỏ vịnh Cam Ranh, bãi Chà cát trắng và hải sản tươi', 0),
  (47, 'Rừng dừa Bảy Mẫu', 'Hội An', 'Rừng dừa nước ven sông Hoài, đi thuyền nướng bánh xèo giữa tán dừa', 30000),
  (48, 'Lăng Cô', 'Thừa Thiên Huế', 'Vịnh biển đẹp nhất miền Trung, cát trắng và núi Bắc Hải Vân', 0),
  (49, 'Chùa Linh Ứng', 'Đà Nẵng', 'Chùa trên bán đảo Sơn Trà với tượng Phật Bà Quan Âm cao 67m', 0),
  (50, 'Làng hoa Đà Lạt', 'Đà Lạt', 'Làng hoa Trại Mát với hoa cúc, hoa hồng và đồi chè Cầu Đất lân cận', 0)
) AS v(g, name, location, descr, fee)
WHERE td.destination_name = 'Seed Destination ' || v.g;

-- promotions: 50 unique active codes
UPDATE promotions AS p
SET promotion_name = v.name, discount_percentage = v.pct,
    start_date = CURRENT_DATE - 30, end_date = CURRENT_DATE + 180,
    description = v.descr, promotion_code = v.code, is_active = true,
    usage_limit = v.lim, used_count = 0, min_order_amount = v.min_order
FROM (VALUES
  (1, 'Ưu đãi HALONG15', 15, 'Giảm 15% cho tour Hang Sửng Sốt', 'HALONG15', 100, 1500000),
  (2, 'Ưu đãi LANHA18', 18, 'Giảm 18% cho tour Vịnh Lan Hạ', 'LANHA18', 80, 2000000),
  (3, 'Ưu đãi CATBA12', 12, 'Giảm 12% cho tour Đảo Cát Bà', 'CATBA12', 120, 1500000),
  (4, 'Ưu đãi TRANGAN10', 10, 'Giảm 10% cho tour Chùa Bái Đính', 'TRANGAN10', 100, 1200000),
  (5, 'Ưu đãi SAPA20', 20, 'Giảm 20% cho tour Thị trấn Sa Pa', 'SAPA20', 60, 3000000),
  (6, 'Ưu đãi TAVAN15', 15, 'Giảm 15% cho tour Thung lũng Tả Van', 'TAVAN15', 80, 2000000),
  (7, 'Ưu đãi DONGVAN12', 12, 'Giảm 12% cho tour Phố cổ Đồng Văn', 'DONGVAN12', 100, 2500000),
  (8, 'Ưu đãi MAPILENG18', 18, 'Giảm 18% cho tour Đèo Mã Pí Lèng', 'MAPILENG18', 50, 4000000),
  (9, 'Ưu đãi MOCHAU10', 10, 'Giảm 10% cho tour Đồi chè Mộc Châu', 'MOCHAU10', 100, 1500000),
  (10, 'Ưu đãi MUCANGCHAI15', 15, 'Giảm 15% cho tour Ruộng bậc thang Mù Cang Chải', 'MUCANGCHAI15', 60, 2500000),
  (11, 'Ưu đãi BABE12', 12, 'Giảm 12% cho tour Hồ Ba Bể', 'BABE12', 80, 2000000),
  (12, 'Ưu đãi HANOI08', 8, 'Giảm 8% cho tour Thác Bản Giốc', 'HANOI08', 200, 700000),
  (13, 'Ưu đãi HOIAN15', 15, 'Giảm 15% cho tour Hồ Hoàn Kiếm', 'HOIAN15', 100, 2500000),
  (14, 'Ưu đãi BANA20', 20, 'Giảm 20% cho tour Chùa Cầu Hội An', 'BANA20', 60, 3000000),
  (15, 'Ưu đãi CULAOCHAM12', 12, 'Giảm 12% cho tour Bán đảo Sơn Trà', 'CULAOCHAM12', 80, 2500000),
  (16, 'Ưu đãi HUE10', 10, 'Giảm 10% cho tour Đảo Cù Lao Chàm', 'HUE10', 120, 1500000),
  (17, 'Ưu đãi PHONGNHA15', 15, 'Giảm 15% cho tour Đại Nội Huế', 'PHONGNHA15', 80, 2500000),
  (18, 'Ưu đãi THIENDUONG12', 12, 'Giảm 12% cho tour Hang Phong Nha', 'THIENDUONG12', 80, 2000000),
  (19, 'Ưu đãi QUYNHON18', 18, 'Giảm 18% cho tour Hang Thiên Đường', 'QUYNHON18', 60, 3000000),
  (20, 'Ưu đãi PHUYEN10', 10, 'Giảm 10% cho tour Kỳ Co - Eo Gió', 'PHUYEN10', 100, 2000000),
  (21, 'Ưu đãi LYSON12', 12, 'Giảm 12% cho tour Gành Đá Đĩa', 'LYSON12', 100, 1500000),
  (22, 'Ưu đãi HONMUN20', 20, 'Giảm 20% cho tour Đảo Lý Sơn', 'HONMUN20', 60, 4000000),
  (23, 'Ưu đãi VINPEARL15', 15, 'Giảm 15% cho tour Hòn Mun', 'VINPEARL15', 80, 3000000),
  (24, 'Ưu đãi VINHHY12', 12, 'Giảm 12% cho tour Vinpearl Land Nha Trang', 'VINHHY12', 80, 2500000),
  (25, 'Ưu đãi DALAT18', 18, 'Giảm 18% cho tour Vịnh Vĩnh Hy', 'DALAT18', 80, 2500000),
  (26, 'Ưu đãi TADUNG10', 10, 'Giảm 10% cho tour Hồ Tuyền Lâm', 'TADUNG10', 80, 2500000),
  (27, 'Ưu đãi HOLAK12', 12, 'Giảm 12% cho tour Hồ Tà Đùng', 'HOLAK12', 80, 2000000),
  (28, 'Ưu đãi PLEIKU08', 8, 'Giảm 8% cho tour Hồ Lak', 'PLEIKU08', 120, 1500000),
  (29, 'Ưu đãi MANGDEN15', 15, 'Giảm 15% cho tour Biển Hồ Pleiku', 'MANGDEN15', 80, 2000000),
  (30, 'Ưu đãi MUINE12', 12, 'Giảm 12% cho tour Măng Đen', 'MUINE12', 100, 1500000),
  (31, 'Ưu đãi BAISAO20', 20, 'Giảm 20% cho tour Bãi Sao Phú Quốc', 'BAISAO20', 50, 5000000),
  (32, 'Ưu đãi HONTHOM18', 18, 'Giảm 18% cho tour Đảo Hòn Thơm', 'HONTHOM18', 60, 5000000),
  (33, 'Ưu đãi CONDAO20', 20, 'Giảm 20% cho tour Vịnh Côn Đảo', 'CONDAO20', 40, 6000000),
  (34, 'Ưu đãi VUNGTAU12', 12, 'Giảm 12% cho tour Bãi Trước Vũng Tàu', 'VUNGTAU12', 120, 1500000),
  (35, 'Ưu đãi CANGIO10', 10, 'Giảm 10% cho tour Rừng ngập mặn Cần Giờ', 'CANGIO10', 150, 700000),
  (36, 'Ưu đãi BADEN12', 12, 'Giảm 12% cho tour Núi Bà Đen', 'BADEN12', 120, 900000),
  (37, 'Ưu đãi BENTRE10', 10, 'Giảm 10% cho tour Vườn dừa Bến Tre', 'BENTRE10', 120, 1500000),
  (38, 'Ưu đãi CAIRANG15', 15, 'Giảm 15% cho tour Bến Ninh Kiều', 'CAIRANG15', 100, 1500000),
  (39, 'Ưu đãi CHAUDOC12', 12, 'Giảm 12% cho tour Chợ Châu Đốc', 'CHAUDOC12', 100, 1500000),
  (40, 'Ưu đãi TRAMCHIM10', 10, 'Giảm 10% cho tour Tràm Chim', 'TRAMCHIM10', 100, 1500000),
  (41, 'Ưu đãi DATMUI15', 15, 'Giảm 15% cho tour Mũi Cà Mau', 'DATMUI15', 80, 2500000),
  (42, 'Ưu đãi BACLIEU12', 12, 'Giảm 12% cho tour Nhà hát Bạc Liêu', 'BACLIEU12', 100, 1500000),
  (43, 'Ưu đãi BINHHUNG10', 10, 'Giảm 10% cho tour Biển Bình Hưng', 'BINHHUNG10', 100, 1500000),
  (44, 'Ưu đãi CATTIEN15', 15, 'Giảm 15% cho tour Vườn quốc gia Nam Cát Tiên', 'CATTIEN15', 80, 2000000),
  (45, 'Ưu đãi TRIAN12', 12, 'Giảm 12% cho tour Hồ Trị An', 'TRIAN12', 100, 1500000),
  (46, 'Ưu đãi BINHBA18', 18, 'Giảm 18% cho tour Đảo Bình Ba', 'BINHBA18', 60, 2000000),
  (47, 'Ưu đãi BAYMAU10', 10, 'Giảm 10% cho tour Rừng dừa Bảy Mẫu', 'BAYMAU10', 150, 700000),
  (48, 'Ưu đãi LANGCO12', 12, 'Giảm 12% cho tour Lăng Cô', 'LANGCO12', 100, 1500000),
  (49, 'Ưu đãi SONTRA10', 10, 'Giảm 10% cho tour Chùa Linh Ứng', 'SONTRA10', 120, 900000),
  (50, 'Ưu đãi CAUDAT12', 12, 'Giảm 12% cho tour Làng hoa Đà Lạt', 'CAUDAT12', 120, 900000)
) AS v(g, name, pct, descr, code, lim, min_order)
WHERE p.promotion_name = 'Seed Promo ' || v.g;

-- Clear guide links first so the overlap trigger never sees a stale guide.
UPDATE tours SET tour_guide_id = NULL WHERE tour_name LIKE 'Seed Tour %';

-- tours: new names, polished itineraries, links and status
UPDATE tours AS t
SET tour_name = v.name, tour_description = v.descr, tour_status = 'OPEN',
    tour_duration_days = v.days,
    accommodation_id = (SELECT accommodation_id FROM accommodations WHERE accommodation_name = v.acc LIMIT 1),
    tour_guide_id = (SELECT tour_guide_id FROM tour_guides WHERE tour_guide_name = v.guide LIMIT 1),
    promotion_id = (SELECT promotion_id FROM promotions WHERE promotion_code = v.code LIMIT 1)
FROM (VALUES
  (1, 'Vịnh Hạ Long Ngọc Đảo 2N1Đ', 'Ngày 1: Xe đón tại Hà Nội, đi Hạ Long, lên tàu ngắm vịnh, ghé hang Sửng Sốt và đảo Ti Tốp, ăn hải sản trên vịnh, nhận phòng|Ngày 2: Chèo kayak ngắm vịnh, thăm động Thiên Cung, mua sắm đặc sản rồi về Hà Nội', 2, 'Hạ Long Plaza Hotel', 'Nguyễn Văn Hùng', 'HALONG15'),
  (2, 'Hạ Long - Lan Hạ 3N2Đ', 'Ngày 1: Xe đón Hà Nội đi Hải Phòng, tàu qua vịnh Lan Hạ, tắm biển Cát Bà, nhận phòng|Ngày 2: Chèo kayak đảo Khỉ, ghé làng chài Vạn Hòa, thưởng thức mực nướng và hải sản tươi|Ngày 3: Leo Ngu Lam Peak ngắm toàn cảnh quần đảo, xe về Hà Nội', 3, 'Lan Hạ Boutique Resort', 'Trần Thị Mai', 'LANHA18'),
  (3, 'Cát Bà Đảo Xanh 2N1Đ', 'Ngày 1: Đón tại Hải Phòng, tàu ra đảo Cát Bà, tắm bãi Cát Cò, ăn tối bánh đa cua|Ngày 2: Khám phá vịnh Lan Hạ bằng kayak, ghé làng chài, chiều tàu về đất liền', 2, 'Cát Bà Eco Homestay', 'Lê Văn Đức', 'CATBA12'),
  (4, 'Ninh Bình - Tràng An 2N1Đ', 'Ngày 1: Xe đón Hà Nội, thuyền Tam Cốc qua ruộng lúa, viếng chùa Bái Đính, nhận phòng Ninh Bình|Ngày 2: Thuyền Tràng An qua hang Đá Vôi, chùa Trì Nguyên, ăn cơm cháy rồi về Hà Nội', 2, 'Tràng An Riverside Homestay', 'Phạm Thị Ngọc', 'TRANGAN10'),
  (5, 'Sa Pa - Fansipan 3N2Đ', 'Ngày 1: Xe đón Hà Nội lên Sa Pa, ngắm ruộng bậc thang, ăn lẩu cá hồi, nhận phòng|Ngày 2: Cáp treo Fansipan 3143m, chùa Bảo Án, dạo thung lũng Mường Hoa|Ngày 3: Thác Bạc và cầu Rầm, thử bánh cuốn Sa Pa, xe về Hà Nội', 3, 'Sa Pa View Resort', 'Hoàng Văn Long', 'SAPA20'),
  (6, 'Sa Pa - Tả Van 2N1Đ', 'Ngày 1: Xe đón tại Sa Pa đi Tả Van, trải nghiệm cày ruộng bậc thang, tối lửa trại tại homestay|Ngày 2: Đi bộ bản Mường Hoa, chụp ruộng bậc thang lúc bình minh, về lại Sa Pa', 2, 'Tả Van Mountain Homestay', 'Đặng Thị Hoa', 'TAVAN15'),
  (7, 'Hà Giang - Đồng Văn 3N2Đ', 'Ngày 1: Xe đón Hà Nội đi Hà Giang, vượt đèo Bắc Lũng, đến phố cổ Đồng Văn, nhận phòng|Ngày 2: Cột mốc số 0, phố cổ Đồng Văn, đèo Mã Pí Lèng ngắm sông Nho Quế|Ngày 3: Làng Lùng Tám, chợ phiên Đồng Văn, xe về Hà Nội', 3, 'Đồng Văn Old Town Hotel', 'Bùi Văn Tiến', 'DONGVAN12'),
  (8, 'Hà Giang - Mã Pí Lèng 4N3Đ', 'Ngày 1: Xe đón Hà Nội, đi Hà Giang, dừng chân đèo Bắc Lũng, lưu trú tại thị trấn|Ngày 2: Đồng Văn, cột mốc số 0, đèo Mã Pí Lèng hùng vĩ|Ngày 3: Đò sông Nho Quế, bản Pa La, đồi chè Lùng Tám|Ngày 4: Chợ phiên Đồng Văn, mua sắm đặc sản, xe về Hà Nội', 4, 'Mã Pí Lèng View Homestay', 'Ngô Thị Ly', 'MAPILENG18'),
  (9, 'Mộc Châu - Mai Châu 3N2Đ', 'Ngày 1: Xe đón Hà Nội đi Mộc Châu, đồi chè xanh, thác Đải Yên, nhận phòng|Ngày 2: Về Mai Châu, đi xe đạp bản Lác, thưởng thức cơm nếp và rượu cần|Ngày 3: Chợ Mộc Châu, mua trái cây, xe về Hà Nội', 3, 'Mộc Châu Tea Hill Resort', 'Dương Văn Khoa', 'MOCHAU10'),
  (10, 'Mù Cang Chải Sắc Vàng 3N2Đ', 'Ngày 1: Xe đón Hà Nội đi Yên Bái, vượt đèo Khau Phạ, ngắm ruộng bậc thang|Ngày 2: Bản Dìu và Lìm Mong, chụp ruộng bậc thang mùa nước đổ, ăn cơm lam|Ngày 3: Ghé làng người Mông, tìm hiểu dệt lụa, xe về Hà Nội', 3, 'Mù Cang Chải View Homestay', 'Vũ Thị Hạnh', 'MUCANGCHAI15'),
  (11, 'Ba Bể - Bản Giốc 4N3Đ', 'Ngày 1: Xe đón Hà Nội đi Bắc Kạn, thuyền hồ Ba Bể, ghé hang Pắc Bó|Ngày 2: Thác Đầu Đẳng, bản Pacak, tắm hồ nước ngọt giữa rừng|Ngày 3: Đi Cao Bằng, thác Bản Giốc, động Ngũ Bồ|Ngày 4: Ngắm sông Quây Sơn, xe về Hà Nội', 4, 'Ba Bể Lake Resort', 'Đỗ Văn Minh', 'BABE12'),
  (12, 'Hà Nội Trọn Vẹn 1N', 'Ngày 1: Hồ Hoàn Kiếm, chùa Trấn Quốc, Văn Miếu Quốc Tử Giám, cà phê trứng và bún chả, kết thúc tại Nhà hát Lớn', 1, 'Hà Nội Old Quarter Hotel', 'Trịnh Thị Thu', 'HANOI08'),
  (13, 'Đà Nẵng - Hội An 3N2Đ', 'Ngày 1: Đón tại Đà Nẵng, bán đảo Sơn Trà, chùa Linh Ứng, tắm Mỹ Khê|Ngày 2: Đi Hội An, chùa Cầu, phố cổ đèn lồng, thả hoa đăng, ăn cao lầu|Ngày 3: Làng nghề mỹ nghệ, chợ Đà Nẵng, xe về sân bay', 3, 'Hội An Riverside Boutique', 'Hồ Văn Phúc', 'HOIAN15'),
  (14, 'Đà Nẵng - Bà Nà Hills Kỳ Quan 2N1Đ', 'Ngày 1: Cáp treo Bà Nà Hills, Cầu Vàng, làng Pháp, công viên giải trí, tối về Đà Nẵng|Ngày 2: Bảo tàng Điêu khắc Chăm, chùa Linh Ứng, bán đảo Sơn Trà, ăn mì Quảng', 2, 'Đà Nẵng Bay Hotel', 'Nguyễn Thị Duyên', 'BANA20'),
  (15, 'Hội An - Cù Lao Chàm 3N2Đ', 'Ngày 1: Hội An đón, tàu ra Cù Lao Chàm, tắm bãi Bim, nhận phòng homestay|Ngày 2: Lặn ngắm san hô, ghé làng chài, thưởng thức hải sản tối|Ngày 3: Chùa Tân Thành, tàu về Cửa Đại, dạo phố cổ', 3, 'Cù Lao Chàm Eco Homestay', 'Cao Văn Đạt', 'CULAOCHAM12'),
  (16, 'Huế - Đại Nội 2N1Đ', 'Ngày 1: Huế đón, Đại Nội, chùa Thiên Mụ, đò thả hoa đăng trên sông Hương|Ngày 2: Lăng Tự Đức, lăng Khải Định, ăn bún bò và chè cúng đình', 2, 'Huế Heritage Hotel', 'Lê Thị Kim', 'HUE10'),
  (17, 'Huế - Phong Nha 3N2Đ', 'Ngày 1: Xe đón Huế đi Phong Nha, thuyền hang Phong Nha, nhận phòng|Ngày 2: Hang Thiên Đường, chèo thuyền sông Son, ngắm nhũ đá|Ngày 3: Đi bộ rừng nguyên sinh, ăn cá suối, xe về Huế', 3, 'Phong Nha Forest Lodge', 'Phan Văn Cường', 'PHONGNHA15'),
  (18, 'Phong Nha - Thiên Đường 2N1Đ', 'Ngày 1: Đón tại Đồng Hới, hang Thiên Đường, thuyền sông Son, lưu trú Phong Nha|Ngày 2: Hang Phong Nha, suối Moọc, chiều xe về Đồng Hới', 2, 'Phong Nha Cave Resort', 'Đinh Thị Oanh', 'THIENDUONG12'),
  (19, 'Quy Nhơn - Kỳ Co 3N2Đ', 'Ngày 1: Đón sân bay Phù Cát, tháp Bánh Ít, tắm bãi biển Quy Nhơn, ăn bánh xèo tôm|Ngày 2: Kỳ Co - Eo Gió, lặn san hô, đá bàn Cù Hòa|Ngày 3: Chùa Long Khánh, chợ cá, xe về sân bay', 3, 'Quy Nhơn Seaside Hotel', 'Lâm Văn Tài', 'QUYNHON18'),
  (20, 'Phú Yên - Gành Đá Đĩa 3N2Đ', 'Ngày 1: Đón Tuy Hòa, Gành Đá Đĩa, nhà thờ Mằng Lăng, ăn cá ngừ đại dương|Ngày 2: Vũng Chùa - đảo Yến, bãi Xép, tắm biển Phú Yên|Ngày 3: Tháp Nhạn, chợ Tuy Hòa, xe về sân bay', 3, 'Phú Yên Sunrise Hotel', 'Trần Thị Cẩm', 'PHUYEN10'),
  (21, 'Lý Sơn Ngọc Đảo 2N1Đ', 'Ngày 1: Tàu từ Quảng Ngãi ra Lý Sơn, đảo Bé, chùa Hang, tắm biển xanh|Ngày 2: Đỉnh Thới Lới ngắm toàn đảo, ruộng tỏi, tàu về đất liền', 2, 'Lý Sơn Sea Homestay', 'Nguyễn Văn Sơn', 'LYSON12'),
  (22, 'Nha Trang - Hòn Mun 4N3Đ', 'Ngày 1: Xe đón TP.HCM đi Nha Trang, nhận phòng, tắm biển|Ngày 2: Tàu ra Hòn Mun, lặn san hô rạn đảo đầu tiên của Việt Nam|Ngày 3: Đảo Điệp Sơn, chèo paddle, hải sản tối|Ngày 4: Tháp Bà Ponagar, chợ Đầm, xe về TP.HCM', 4, 'Nha Trang Coral Resort', 'Hồ Thị Hồng', 'HONMUN20'),
  (23, 'Nha Trang - Vinpearl 3N2Đ', 'Ngày 1: Đón TP.HCM, đến Nha Trang, Vinpearl Land, công viên nước và thủy cung|Ngày 2: Hòn Mun lặn biển, thưởng thức hải sản, dạo phố đêm|Ngày 3: Tháp Bà Ponagar, chợ Đầm, xe về TP.HCM', 3, 'Nha Trang City Hotel', 'Văn Văn Toàn', 'VINPEARL15'),
  (24, 'Ninh Thuận - Vĩnh Hy 3N2Đ', 'Ngày 1: Xe đón TP.HCM đi Phan Rang, vịnh Vĩnh Hy, tàu ngắm vịnh|Ngày 2: Lặn san hô bãi Bà Giàn, thưởng thức rượu nho và hải sản|Ngày 3: Tháp Cham Po Klong Garai, xe về TP.HCM', 3, 'Vĩnh Hy Bay Resort', 'Đoàn Thị Liên', 'VINHHY12'),
  (25, 'Đà Lạt Mây Phủ 3N2Đ', 'Ngày 1: Xe đón TP.HCM đi Đà Lạt, hồ Xuân Hương, chợ đêm, nhận phòng|Ngày 2: Đồi chè Cầu Đất, thung lũng Tình Yêu, đồi mây|Ngày 3: Lăng Bảo Đại, làng hoa, xe về TP.HCM', 3, 'Đà Lạt Pine Hotel', 'Lý Văn Hải', 'DALAT18'),
  (26, 'Đà Lạt - Tà Đùng 3N2Đ', 'Ngày 1: Xe đón TP.HCM đi Đà Lạt, tiếp tục đến Tà Đùng, ngắm hồ từ đỉnh đồi|Ngày 2: Chèo sup hồ Tà Đùng, ghé thác Liêng Nung, ăn cá lóc nướng|Ngày 3: Trở lại Đà Lạt, ghé đồi chè Cầu Đất, xe về TP.HCM', 3, 'Tà Đùng Lake Homestay', 'Trần Thị Xuân', 'TADUNG10'),
  (27, 'Buôn Ma Thuột - Hồ Lak 3N2Đ', 'Ngày 1: Đón sân bay Buôn Ma Thuột, đồi cà phê, bảo tàng cà phê, nhận phòng|Ngày 2: Hồ Lak, đi thuyền rồng, làng Ñăng, trải nghiệm cưỡi voi|Ngày 3: Thác Dray Sáp, mua cà phê, xe về sân bay', 3, 'Lak Lake Bungalow', 'Nguyễn Văn Hòa', 'HOLAK12'),
  (28, 'Pleiku - Biển Hồ 3N2Đ', 'Ngày 1: Đón sân bay Pleiku, Biển Hồ, chùa Bồ Đề, ăn mì Quảng|Ngày 2: Thác K50, đồi chè Bầu Cạn, tối lửa trại cao nguyên|Ngày 3: Chợ Đông Pleiku, mua đặc sản, xe về sân bay', 3, 'Pleiku Lake View Hotel', 'Vũ Thị Mỹ', 'PLEIKU08'),
  (29, 'Măng Đen Cao Nguyên 3N2Đ', 'Ngày 1: Đón Kon Tum, đi Măng Đen, rừng thông cô tiên, hồ nhỏ, nhận phòng|Ngày 2: Đi bộ rừng nguyên sinh, thác K50, ăn cá suối|Ngày 3: Cầu treo Kon Kơ Tu, xe về Kon Tum', 3, 'Măng Đen Eco Lodge', 'Đặng Văn Hùng', 'MANGDEN15'),
  (30, 'Mũi Né Cát Bay 2N1Đ', 'Ngày 1: Xe đón TP.HCM đi Phan Thiết, đồi cát bay Mũi Né, tắm biển, ăn bánh canh chả cá|Ngày 2: Suối Tiên, tháp Po Shanu, chiều xe về TP.HCM', 2, 'Mũi Né Beach Resort', 'Bùi Thị Nga', 'MUINE12'),
  (31, 'Phú Quốc Bãi Sao 4N3Đ', 'Ngày 1: Bay đi Phú Quốc, Bãi Sao, tắm biển, hoàng hôn Dinh Cậu|Ngày 2: Nam đảo, rừng nguyên sinh, suối Tranh, chợ đêm Dương Đông|Ngày 3: Vinpearl Safari, cáp treo Hòn Thơm, ăn hải sản|Ngày 4: Chợ Dương Đông, bay về TP.HCM', 4, 'Phú Quốc Bãi Sao Resort', 'Phạm Văn Nam', 'BAISAO20'),
  (32, 'Phú Quốc Hòn Thơm 4N3Đ', 'Ngày 1: Bay đi Phú Quốc, cáp treo ra Hòn Thơm, tắm Bãi Hàng|Ngày 2: Vinpearl Aquatopia, công viên giải trí, tối chợ đêm|Ngày 3: Bãi Sao, Dinh Cậu, ngắm hoàng hôn|Ngày 4: Mua sắm đặc sản, bay về TP.HCM', 4, 'Phú Quốc Sunset Hotel', 'Ngô Thị Trang', 'HONTHOM18'),
  (33, 'Côn Đảo Thiên Đường 3N2Đ', 'Ngày 1: Bay đi Côn Đảo, tàu ra đảo, tắm Bãi Âu, nhận phòng|Ngày 2: Vịnh Côn Đảo, lặn san hô, đảo Bảy Cạnh, ăn hải sản|Ngày 3: Di tích Côn Đảo, chùa Ngoại, bay về TP.HCM', 3, 'Côn Đảo Turtle Resort', 'Dương Văn Hiếu', 'CONDAO20'),
  (34, 'Vũng Tàu - Long Hải 2N1Đ', 'Ngày 1: Xe đón TP.HCM đi Vũng Tàu, Bãi Trước, tượng Chúa Kitô, ăn bánh khọt|Ngày 2: Long Hải, bãi Dâu, núi Minh Đạm, chiều về TP.HCM', 2, 'Vũng Tàu Ocean Hotel', 'Lê Thị Phương', 'VUNGTAU12'),
  (35, 'Cần Giờ Rừng Ngập Mặn 1N', 'Ngày 1: TP.HCM đi Cần Giờ, tàu dọc rừng ngập mặn, ăn tôm cá rừng, tắm biển Cần Giờ, chiều về TP.HCM', 1, 'Cần Giờ Mangrove Homestay', 'Đỗ Văn Khánh', 'CANGIO10'),
  (36, 'Tây Ninh - Núi Bà Đen 1N', 'Ngày 1: TP.HCM đi Tây Ninh, cáp treo Núi Bà Đen, chùa Bà, tắm suối đá, ăn bánh tét, về TP.HCM', 1, 'Tây Ninh Sunset Hotel', 'Hoàng Thị Vân', 'BADEN12'),
  (37, 'Mỹ Tho - Bến Tre 2N1Đ', 'Ngày 1: TP.HCM đi Mỹ Tho, tàu sông Tiền, vườn trái cây Bến Tre, ăn trái cây|Ngày 2: Làng nghề dừa, chèo xuồng dọc kênh rạch, chiều về TP.HCM', 2, 'Bến Tre Coconut Homestay', 'Trịnh Văn Bình', 'BENTRE10'),
  (38, 'Cần Thơ - Chợ Nổi Cái Răng Sông Hậu 2N1Đ', 'Ngày 1: TP.HCM đi Cần Thơ, bến Ninh Kiều, chợ đêm, ăn bánh pía|Ngày 2: Chợ nổi Cái Răng lúc bình minh, lò gốm Phong Điền, vườn xoài, về TP.HCM', 2, 'Cần Thơ Riverside Hotel', 'Nguyễn Thị Ánh', 'CAIRANG15'),
  (39, 'An Giang - Châu Đốc 2N1Đ', 'Ngày 1: TP.HCM đi Châu Đốc, chợ Châu Đốc, miếu Bà Chúa Xứ, ăn lẩu cá linh|Ngày 2: Núi Sam, chợ Tân Châu, mua đặc sản, xe về TP.HCM', 2, 'Châu Đốc Mekong Hotel', 'Cao Văn Lợi', 'CHAUDOC12'),
  (40, 'Đồng Tháp - Tràm Chim 2N1Đ', 'Ngày 1: TP.HCM đi Đồng Tháp, tràm chim, xuồng ngắm chim, ăn cá lóc nướng trui|Ngày 2: Làng hoa Tân Qui Đông, chợ nổi, chiều về TP.HCM', 2, 'Tràm Chim Eco Homestay', 'Đinh Thị Bé', 'TRAMCHIM10'),
  (41, 'Cà Mau - Đất Mũi 3N2Đ', 'Ngày 1: TP.HCM đi Cà Mau, đi đò ngang, rừng đước, ăn cá bống tôm càng|Ngày 2: Tàu ra Đất Mũi, cột mốc GPS, ngắm biển Tây, lưu trú homestay|Ngày 3: Chợ cá Cà Mau, xe về TP.HCM', 3, 'Cà Mau Đất Mũi Homestay', 'Phan Văn Hòa', 'DATMUI15'),
  (42, 'Bạc Liêu - Sóc Trăng 2N1Đ', 'Ngày 1: TP.HCM đi Bạc Liêu, nhà hát Bạc Liêu, âm nhạc Bạc Liêu và công viên|Ngày 2: Sóc Trăng, chùa Khmer, bánh nếp dừa, chiều về TP.HCM', 2, 'Bạc Liêu Heritage Hotel', 'Lâm Thị Hương', 'BACLIEU12'),
  (43, 'Bình Hưng Biển Xanh 2N1Đ', 'Ngày 1: TP.HCM đi Bình Hưng, tắm biển cát trắng, nghỉ dưỡng, ăn bánh canh|Ngày 2: Đồi cát bay, tắm biển sáng sớm, chiều về TP.HCM', 2, 'Bình Hưng Beach Resort', 'Trần Văn Phát', 'BINHHUNG10'),
  (44, 'Nam Cát Tiên Rừng Xanh 2N1Đ', 'Ngày 1: TP.HCM đi Nam Cát Tiên, đi bộ rừng mưa nhiệt đới, tối ngủ rừng|Ngày 2: Xe đạp rừng, xem khỉ và chim, tháp chuông cổ, về TP.HCM', 2, 'Cát Tiên Forest Lodge', 'Lê Văn Thắng', 'CATTIEN15'),
  (45, 'Hồ Trị An 2N1Đ', 'Ngày 1: TP.HCM đi Hồ Trị An, thuyền ngắm hồ, cắm trại, ăn cá nướng|Ngày 2: Đảo trên hồ, đi kayak, chiều về TP.HCM', 2, 'Trị An Lake Homestay', 'Hồ Thị Nhung', 'TRIAN12'),
  (46, 'Nha Trang - Bình Ba 2N1Đ', 'Ngày 1: Bay đi Nha Trang, tàu ra đảo Bình Ba, tắm bãi Chà, ăn hải sản|Ngày 2: Lặn ngắm san hô, cổng trời đảo, chiều về Nha Trang', 2, 'Bình Ba Island Homestay', 'Vũ Văn Dũng', 'BINHBA18'),
  (47, 'Hội An - Rừng Dừa Bảy Mẫu 1N', 'Ngày 1: Hội An đón, đi thuyền rừng dừa Bảy Mẫu, nướng bánh xèo trên thuyền, thả hoa đăng, kết thúc tại phố cổ', 1, 'Hội An Garden Homestay', 'Nguyễn Thị Ngọc Lan', 'BAYMAU10'),
  (48, 'Huế - Lăng Cô 2N1Đ', 'Ngày 1: Huế đón, đi Lăng Cô, tắm biển, nghỉ dưỡng vịnh biển đẹp|Ngày 2: Đèo Hải Vân, làng Phước Điền, ăn bún bò, xe về Huế', 2, 'Lăng Cô Bay Resort', 'Đặng Văn Phi', 'LANGCO12'),
  (49, 'Đà Nẵng - Sơn Trà 1N', 'Ngày 1: Đà Nẵng đón, bán đảo Sơn Trà leo núi, chùa Linh Ứng, tắm Mỹ Khê, ăn mì Quảng, kết thúc tại cầu Rồng', 1, 'Đà Nẵng Sơn Trà Boutique', 'Bùi Thị Sen', 'SONTRA10'),
  (50, 'Đà Lạt - Đồi Chè Cầu Đất 1N', 'Ngày 1: Đà Lạt đón, xe lên Cầu Đất, tham quan đồi chè, uống trà atiso, chụp ảnh, ghé làng hoa, về Đà Lạt', 1, 'Cầu Đất Tea Hill Homestay', 'Trần Văn Khôi', 'CAUDAT12')
) AS v(g, name, descr, days, acc, guide, code)
WHERE t.tour_name = 'Seed Tour ' || v.g;

-- departures: future dates, realistic prices and real meeting points.
-- departure_booked_slots is deliberately preserved (63 active bookings).
UPDATE tour_departures AS d
SET departure_start_date = v."start", departure_end_date = v."end",
    departure_capacity = v.cap, departure_price = v.price,
    departure_meeting_point = v.meeting, departure_status = 'OPEN'
FROM (VALUES
  (1, 'Vịnh Hạ Long Ngọc Đảo 2N1Đ', TIMESTAMP '2027-01-16 08:00:00', TIMESTAMP '2027-01-17 10:00:00', 24, 2490000, 'Hà Nội - Văn Miếu Quốc Tử Giám, Đống Đa'),
  (2, 'Hạ Long - Lan Hạ 3N2Đ', TIMESTAMP '2027-01-22 08:00:00', TIMESTAMP '2027-01-24 10:00:00', 22, 3990000, 'Hà Nội - Nhà hát Lớn, Hoàn Kiếm'),
  (3, 'Cát Bà Đảo Xanh 2N1Đ', TIMESTAMP '2027-01-28 08:00:00', TIMESTAMP '2027-01-29 10:00:00', 20, 2190000, 'Hải Phòng - Bến tàu Cát Bà, quận Hải An'),
  (4, 'Ninh Bình - Tràng An 2N1Đ', TIMESTAMP '2027-02-03 08:00:00', TIMESTAMP '2027-02-04 10:00:00', 24, 2290000, 'Hà Nội - Nhà hát Lớn, Hoàn Kiếm'),
  (5, 'Sa Pa - Fansipan 3N2Đ', TIMESTAMP '2027-02-09 08:00:00', TIMESTAMP '2027-02-11 10:00:00', 26, 4590000, 'Hà Nội - Văn Miếu Quốc Tử Giám, Đống Đa'),
  (6, 'Sa Pa - Tả Van 2N1Đ', TIMESTAMP '2027-02-14 08:00:00', TIMESTAMP '2027-02-15 10:00:00', 20, 2690000, 'Sa Pa - Quảng trường thị trấn Sa Pa'),
  (7, 'Hà Giang - Đồng Văn 3N2Đ', TIMESTAMP '2027-02-19 08:00:00', TIMESTAMP '2027-02-21 10:00:00', 22, 4290000, 'Hà Nội - Nhà hát Lớn, Hoàn Kiếm'),
  (8, 'Hà Giang - Mã Pí Lèng 4N3Đ', TIMESTAMP '2027-02-25 08:00:00', TIMESTAMP '2027-02-28 10:00:00', 20, 5990000, 'Hà Nội - Văn Miếu Quốc Tử Giám, Đống Đa'),
  (9, 'Mộc Châu - Mai Châu 3N2Đ', TIMESTAMP '2027-03-02 08:00:00', TIMESTAMP '2027-03-04 10:00:00', 24, 3290000, 'Hà Nội - Nhà hát Lớn, Hoàn Kiếm'),
  (10, 'Mù Cang Chải Sắc Vàng 3N2Đ', TIMESTAMP '2027-03-08 08:00:00', TIMESTAMP '2027-03-10 10:00:00', 22, 3790000, 'Hà Nội - Văn Miếu Quốc Tử Giám, Đống Đa'),
  (11, 'Ba Bể - Bản Giốc 4N3Đ', TIMESTAMP '2027-03-14 08:00:00', TIMESTAMP '2027-03-17 10:00:00', 20, 4990000, 'Hà Nội - Nhà hát Lớn, Hoàn Kiếm'),
  (12, 'Hà Nội Trọn Vẹn 1N', TIMESTAMP '2027-03-20 08:00:00', TIMESTAMP '2027-03-20 10:00:00', 30, 1190000, 'Hà Nội - Nhà hát Lớn, Hoàn Kiếm'),
  (13, 'Đà Nẵng - Hội An 3N2Đ', TIMESTAMP '2027-03-25 08:00:00', TIMESTAMP '2027-03-27 10:00:00', 26, 4290000, 'Đà Nẵng - Sân bay quốc tế Đà Nẵng, ga đi'),
  (14, 'Đà Nẵng - Bà Nà Hills Kỳ Quan 2N1Đ', TIMESTAMP '2027-03-30 08:00:00', TIMESTAMP '2027-03-31 10:00:00', 24, 2990000, 'Đà Nẵng - Sân bay quốc tế Đà Nẵng, ga đi'),
  (15, 'Hội An - Cù Lao Chàm 3N2Đ', TIMESTAMP '2027-04-04 08:00:00', TIMESTAMP '2027-04-06 10:00:00', 22, 3990000, 'Hội An - Bến tàu Cửa Đại'),
  (16, 'Huế - Đại Nội 2N1Đ', TIMESTAMP '2027-04-09 08:00:00', TIMESTAMP '2027-04-10 10:00:00', 24, 1990000, 'Huế - Ga Huế, phường Phạm Ngũ Lão'),
  (17, 'Huế - Phong Nha 3N2Đ', TIMESTAMP '2027-04-13 08:00:00', TIMESTAMP '2027-04-15 10:00:00', 24, 3490000, 'Huế - Sân bay quốc tế Phú Bài'),
  (18, 'Phong Nha - Thiên Đường 2N1Đ', TIMESTAMP '2027-04-17 08:00:00', TIMESTAMP '2027-04-18 10:00:00', 22, 2290000, 'Đồng Hới - Sân bay Đồng Hới'),
  (19, 'Quy Nhơn - Kỳ Co 3N2Đ', TIMESTAMP '2027-04-21 08:00:00', TIMESTAMP '2027-04-23 10:00:00', 24, 3790000, 'Quy Nhơn - Sân bay Phù Cát'),
  (20, 'Phú Yên - Gành Đá Đĩa 3N2Đ', TIMESTAMP '2027-04-25 08:00:00', TIMESTAMP '2027-04-27 10:00:00', 22, 3490000, 'Tuy Hòa - Sân bay Phú Yên'),
  (21, 'Lý Sơn Ngọc Đảo 2N1Đ', TIMESTAMP '2027-04-29 08:00:00', TIMESTAMP '2027-04-30 10:00:00', 20, 2590000, 'Quảng Ngãi - Cảng tàu Quảng Phú'),
  (22, 'Nha Trang - Hòn Mun 4N3Đ', TIMESTAMP '2027-05-03 08:00:00', TIMESTAMP '2027-05-06 10:00:00', 26, 5490000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (23, 'Nha Trang - Vinpearl 3N2Đ', TIMESTAMP '2027-05-07 08:00:00', TIMESTAMP '2027-05-09 10:00:00', 24, 4290000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (24, 'Ninh Thuận - Vĩnh Hy 3N2Đ', TIMESTAMP '2027-05-11 08:00:00', TIMESTAMP '2027-05-13 10:00:00', 22, 3990000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (25, 'Đà Lạt Mây Phủ 3N2Đ', TIMESTAMP '2027-05-15 08:00:00', TIMESTAMP '2027-05-17 10:00:00', 26, 3290000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (26, 'Đà Lạt - Tà Đùng 3N2Đ', TIMESTAMP '2027-05-18 08:00:00', TIMESTAMP '2027-05-20 10:00:00', 22, 3590000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (27, 'Buôn Ma Thuột - Hồ Lak 3N2Đ', TIMESTAMP '2027-05-20 08:00:00', TIMESTAMP '2027-05-22 10:00:00', 20, 3490000, 'Buôn Ma Thuột - Sân bay Buôn Ma Thuột'),
  (28, 'Pleiku - Biển Hồ 3N2Đ', TIMESTAMP '2027-05-22 08:00:00', TIMESTAMP '2027-05-24 10:00:00', 22, 3290000, 'Pleiku - Sân bay Pleiku'),
  (29, 'Măng Đen Cao Nguyên 3N2Đ', TIMESTAMP '2027-05-23 08:00:00', TIMESTAMP '2027-05-25 10:00:00', 22, 3390000, 'Kon Tum - Sân bay Măng Đen'),
  (30, 'Mũi Né Cát Bay 2N1Đ', TIMESTAMP '2027-05-24 08:00:00', TIMESTAMP '2027-05-25 10:00:00', 24, 2190000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (31, 'Phú Quốc Bãi Sao 4N3Đ', TIMESTAMP '2027-05-06 08:00:00', TIMESTAMP '2027-05-09 10:00:00', 30, 7990000, 'TP.HCM - Sân bay Tân Sơn Nhất, ga đi'),
  (32, 'Phú Quốc Hòn Thơm 4N3Đ', TIMESTAMP '2027-05-10 08:00:00', TIMESTAMP '2027-05-13 10:00:00', 30, 7490000, 'TP.HCM - Sân bay Tân Sơn Nhất, ga đi'),
  (33, 'Côn Đảo Thiên Đường 3N2Đ', TIMESTAMP '2027-05-13 08:00:00', TIMESTAMP '2027-05-15 10:00:00', 24, 6990000, 'TP.HCM - Sân bay Tân Sơn Nhất, ga đi'),
  (34, 'Vũng Tàu - Long Hải 2N1Đ', TIMESTAMP '2027-05-16 08:00:00', TIMESTAMP '2027-05-17 10:00:00', 26, 1790000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (35, 'Cần Giờ Rừng Ngập Mặn 1N', TIMESTAMP '2027-05-19 08:00:00', TIMESTAMP '2027-05-19 10:00:00', 30, 890000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (36, 'Tây Ninh - Núi Bà Đen 1N', TIMESTAMP '2027-05-21 08:00:00', TIMESTAMP '2027-05-21 10:00:00', 28, 790000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (37, 'Mỹ Tho - Bến Tre 2N1Đ', TIMESTAMP '2027-05-23 08:00:00', TIMESTAMP '2027-05-24 10:00:00', 26, 1590000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (38, 'Cần Thơ - Chợ Nổi Cái Răng Sông Hậu 2N1Đ', TIMESTAMP '2027-05-24 08:00:00', TIMESTAMP '2027-05-25 10:00:00', 26, 1790000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (39, 'An Giang - Châu Đốc 2N1Đ', TIMESTAMP '2027-05-25 08:00:00', TIMESTAMP '2027-05-26 10:00:00', 26, 1890000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (40, 'Đồng Tháp - Tràm Chim 2N1Đ', TIMESTAMP '2027-05-26 08:00:00', TIMESTAMP '2027-05-27 10:00:00', 24, 1690000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (41, 'Cà Mau - Đất Mũi 3N2Đ', TIMESTAMP '2027-05-08 08:00:00', TIMESTAMP '2027-05-10 10:00:00', 22, 2990000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (42, 'Bạc Liêu - Sóc Trăng 2N1Đ', TIMESTAMP '2027-05-11 08:00:00', TIMESTAMP '2027-05-12 10:00:00', 24, 1590000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (43, 'Bình Hưng Biển Xanh 2N1Đ', TIMESTAMP '2027-05-15 08:00:00', TIMESTAMP '2027-05-16 10:00:00', 24, 1890000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (44, 'Nam Cát Tiên Rừng Xanh 2N1Đ', TIMESTAMP '2027-05-18 08:00:00', TIMESTAMP '2027-05-19 10:00:00', 20, 2190000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (45, 'Hồ Trị An 2N1Đ', TIMESTAMP '2027-05-21 08:00:00', TIMESTAMP '2027-05-22 10:00:00', 22, 1690000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (46, 'Nha Trang - Bình Ba 2N1Đ', TIMESTAMP '2027-05-24 08:00:00', TIMESTAMP '2027-05-25 10:00:00', 20, 2690000, 'TP.HCM - Nhà hát Thành phố, Quận 1'),
  (47, 'Hội An - Rừng Dừa Bảy Mẫu 1N', TIMESTAMP '2027-05-26 08:00:00', TIMESTAMP '2027-05-26 10:00:00', 26, 990000, 'Hội An - Chùa Cầu, phố cổ'),
  (48, 'Huế - Lăng Cô 2N1Đ', TIMESTAMP '2027-05-27 08:00:00', TIMESTAMP '2027-05-28 10:00:00', 22, 2290000, 'Huế - Ga Huế, phường Phạm Ngũ Lão'),
  (49, 'Đà Nẵng - Sơn Trà 1N', TIMESTAMP '2027-05-28 08:00:00', TIMESTAMP '2027-05-28 10:00:00', 28, 890000, 'Đà Nẵng - Sân bay quốc tế Đà Nẵng, ga đi'),
  (50, 'Đà Lạt - Đồi Chè Cầu Đất 1N', TIMESTAMP '2027-05-29 08:00:00', TIMESTAMP '2027-05-29 10:00:00', 28, 790000, 'Đà Lạt - Sân bay Liên Khương')
) AS v(g, name, "start", "end", cap, price, meeting)
WHERE d.tour_id = (SELECT tour_id FROM tours WHERE tour_name = v.name LIMIT 1);

-- images: replace all 50 seed tours with destination-matched Wikimedia photos hosted in Cloudinary.
DELETE FROM tour_images
WHERE tour_id IN (SELECT tour_id FROM tours WHERE tour_name IN (
  'Vịnh Hạ Long Ngọc Đảo 2N1Đ',
  'Hạ Long - Lan Hạ 3N2Đ',
  'Cát Bà Đảo Xanh 2N1Đ',
  'Ninh Bình - Tràng An 2N1Đ',
  'Sa Pa - Fansipan 3N2Đ',
  'Sa Pa - Tả Van 2N1Đ',
  'Hà Giang - Đồng Văn 3N2Đ',
  'Hà Giang - Mã Pí Lèng 4N3Đ',
  'Mộc Châu - Mai Châu 3N2Đ',
  'Mù Cang Chải Sắc Vàng 3N2Đ',
  'Ba Bể - Bản Giốc 4N3Đ',
  'Hà Nội Trọn Vẹn 1N',
  'Đà Nẵng - Hội An 3N2Đ',
  'Đà Nẵng - Bà Nà Hills Kỳ Quan 2N1Đ',
  'Hội An - Cù Lao Chàm 3N2Đ',
  'Huế - Đại Nội 2N1Đ',
  'Huế - Phong Nha 3N2Đ',
  'Phong Nha - Thiên Đường 2N1Đ',
  'Quy Nhơn - Kỳ Co 3N2Đ',
  'Phú Yên - Gành Đá Đĩa 3N2Đ',
  'Lý Sơn Ngọc Đảo 2N1Đ',
  'Nha Trang - Hòn Mun 4N3Đ',
  'Nha Trang - Vinpearl 3N2Đ',
  'Ninh Thuận - Vĩnh Hy 3N2Đ',
  'Đà Lạt Mây Phủ 3N2Đ',
  'Đà Lạt - Tà Đùng 3N2Đ',
  'Buôn Ma Thuột - Hồ Lak 3N2Đ',
  'Pleiku - Biển Hồ 3N2Đ',
  'Măng Đen Cao Nguyên 3N2Đ',
  'Mũi Né Cát Bay 2N1Đ',
  'Phú Quốc Bãi Sao 4N3Đ',
  'Phú Quốc Hòn Thơm 4N3Đ',
  'Côn Đảo Thiên Đường 3N2Đ',
  'Vũng Tàu - Long Hải 2N1Đ',
  'Cần Giờ Rừng Ngập Mặn 1N',
  'Tây Ninh - Núi Bà Đen 1N',
  'Mỹ Tho - Bến Tre 2N1Đ',
  'Cần Thơ - Chợ Nổi Cái Răng Sông Hậu 2N1Đ',
  'An Giang - Châu Đốc 2N1Đ',
  'Đồng Tháp - Tràm Chim 2N1Đ',
  'Cà Mau - Đất Mũi 3N2Đ',
  'Bạc Liêu - Sóc Trăng 2N1Đ',
  'Bình Hưng Biển Xanh 2N1Đ',
  'Nam Cát Tiên Rừng Xanh 2N1Đ',
  'Hồ Trị An 2N1Đ',
  'Nha Trang - Bình Ba 2N1Đ',
  'Hội An - Rừng Dừa Bảy Mẫu 1N',
  'Huế - Lăng Cô 2N1Đ',
  'Đà Nẵng - Sơn Trà 1N',
  'Đà Lạt - Đồi Chè Cầu Đất 1N'
));

-- Two distinct Cloudinary image rows per seed tour; safe to rerun.
INSERT INTO tour_images (image_url, tour_id)
SELECT v.url, t.tour_id
FROM (VALUES
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-ha-long-01.jpg', 'Vịnh Hạ Long Ngọc Đảo 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-lan-ha-01.jpg', 'Vịnh Hạ Long Ngọc Đảo 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-lan-ha-01.jpg', 'Hạ Long - Lan Hạ 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-cat-ba-01.jpg', 'Hạ Long - Lan Hạ 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-cat-ba-01.jpg', 'Cát Bà Đảo Xanh 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-lan-ha-01.jpg', 'Cát Bà Đảo Xanh 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-trang-an-01.jpg', 'Ninh Bình - Tràng An 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-tam-coc-01.jpg', 'Ninh Bình - Tràng An 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-sapa-01.jpg', 'Sa Pa - Fansipan 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-fansipan-01.jpg', 'Sa Pa - Fansipan 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-sapa-01.jpg', 'Sa Pa - Tả Van 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-fansipan-01.jpg', 'Sa Pa - Tả Van 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-ha-giang-01.jpg', 'Hà Giang - Đồng Văn 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-ma-pi-leng-01.jpg', 'Hà Giang - Đồng Văn 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-ma-pi-leng-01.jpg', 'Hà Giang - Mã Pí Lèng 4N3Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-ha-giang-01.jpg', 'Hà Giang - Mã Pí Lèng 4N3Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-moc-chau-01.jpg', 'Mộc Châu - Mai Châu 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-mu-cang-chai-01.jpg', 'Mộc Châu - Mai Châu 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-mu-cang-chai-01.jpg', 'Mù Cang Chải Sắc Vàng 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-sapa-01.jpg', 'Mù Cang Chải Sắc Vàng 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796390982/tour-images/vn-ba-be-01.jpg', 'Ba Bể - Bản Giốc 4N3Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-ban-gioc-01.jpg', 'Ba Bể - Bản Giốc 4N3Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-hanoi-01.jpg', 'Hà Nội Trọn Vẹn 1N'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-hanoi-02.jpg', 'Hà Nội Trọn Vẹn 1N'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-da-nang-01.jpg', 'Đà Nẵng - Hội An 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-hoi-an-01.jpg', 'Đà Nẵng - Hội An 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-ba-na-01.jpg', 'Đà Nẵng - Bà Nà Hills Kỳ Quan 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-da-nang-01.jpg', 'Đà Nẵng - Bà Nà Hills Kỳ Quan 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-hoi-an-01.jpg', 'Hội An - Cù Lao Chàm 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-cu-lao-cham-01.jpg', 'Hội An - Cù Lao Chàm 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-hue-01.jpg', 'Huế - Đại Nội 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-da-nang-01.jpg', 'Huế - Đại Nội 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-hue-01.jpg', 'Huế - Phong Nha 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-phong-nha-01.jpg', 'Huế - Phong Nha 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-phong-nha-01.jpg', 'Phong Nha - Thiên Đường 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-hue-01.jpg', 'Phong Nha - Thiên Đường 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-quy-nhon-01.jpg', 'Quy Nhơn - Kỳ Co 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-phu-yen-01.jpg', 'Quy Nhơn - Kỳ Co 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-phu-yen-01.jpg', 'Phú Yên - Gành Đá Đĩa 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-quy-nhon-01.jpg', 'Phú Yên - Gành Đá Đĩa 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-ly-son-01.jpg', 'Lý Sơn Ngọc Đảo 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-cu-lao-cham-01.jpg', 'Lý Sơn Ngọc Đảo 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-nha-trang-01.jpg', 'Nha Trang - Hòn Mun 4N3Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-ninh-thuan-01.jpg', 'Nha Trang - Hòn Mun 4N3Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-nha-trang-01.jpg', 'Nha Trang - Vinpearl 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-ninh-thuan-01.jpg', 'Nha Trang - Vinpearl 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-ninh-thuan-01.jpg', 'Ninh Thuận - Vĩnh Hy 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-nha-trang-01.jpg', 'Ninh Thuận - Vĩnh Hy 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-da-lat-01.jpg', 'Đà Lạt Mây Phủ 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-mang-den-01.jpg', 'Đà Lạt Mây Phủ 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-da-lat-01.jpg', 'Đà Lạt - Tà Đùng 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-lak-lake-01.jpg', 'Đà Lạt - Tà Đùng 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-lak-lake-01.jpg', 'Buôn Ma Thuột - Hồ Lak 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-bien-ho-01.jpg', 'Buôn Ma Thuột - Hồ Lak 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-bien-ho-01.jpg', 'Pleiku - Biển Hồ 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-lak-lake-01.jpg', 'Pleiku - Biển Hồ 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-mang-den-01.jpg', 'Măng Đen Cao Nguyên 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-da-lat-01.jpg', 'Măng Đen Cao Nguyên 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-mui-ne-01.jpg', 'Mũi Né Cát Bay 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-ninh-thuan-01.jpg', 'Mũi Né Cát Bay 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-phu-quoc-01.jpg', 'Phú Quốc Bãi Sao 4N3Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-nha-trang-01.jpg', 'Phú Quốc Bãi Sao 4N3Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-phu-quoc-01.jpg', 'Phú Quốc Hòn Thơm 4N3Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-nha-trang-01.jpg', 'Phú Quốc Hòn Thơm 4N3Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-con-dao-01.jpg', 'Côn Đảo Thiên Đường 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-phu-quoc-01.jpg', 'Côn Đảo Thiên Đường 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391167/tour-images/vn-vung-tau-01.jpg', 'Vũng Tàu - Long Hải 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391149/tour-images/vn-can-gio-01.jpg', 'Vũng Tàu - Long Hải 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391149/tour-images/vn-can-gio-01.jpg', 'Cần Giờ Rừng Ngập Mặn 1N'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-mekong-01.jpg', 'Cần Giờ Rừng Ngập Mặn 1N'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391143/tour-images/vn-tay-ninh-01.jpg', 'Tây Ninh - Núi Bà Đen 1N'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391154/tour-images/vn-cat-tien-01.jpg', 'Tây Ninh - Núi Bà Đen 1N'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391176/tour-images/vn-my-tho-01.jpg', 'Mỹ Tho - Bến Tre 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-mekong-01.jpg', 'Mỹ Tho - Bến Tre 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391183/tour-images/vn-can-tho-01.jpg', 'Cần Thơ - Chợ Nổi Cái Răng Sông Hậu 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-mekong-01.jpg', 'Cần Thơ - Chợ Nổi Cái Răng Sông Hậu 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391190/tour-images/vn-chau-doc-01.jpg', 'An Giang - Châu Đốc 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-mekong-01.jpg', 'An Giang - Châu Đốc 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391195/tour-images/vn-tram-chim-01.jpg', 'Đồng Tháp - Tràm Chim 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-mekong-01.jpg', 'Đồng Tháp - Tràm Chim 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391198/tour-images/vn-ca-mau-01.jpg', 'Cà Mau - Đất Mũi 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-mekong-01.jpg', 'Cà Mau - Đất Mũi 3N2Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391202/tour-images/vn-bac-lieu-01.jpg', 'Bạc Liêu - Sóc Trăng 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391183/tour-images/vn-can-tho-01.jpg', 'Bạc Liêu - Sóc Trăng 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391309/tour-images/vn-binh-hung-01.jpg', 'Bình Hưng Biển Xanh 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-nha-trang-01.jpg', 'Bình Hưng Biển Xanh 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391154/tour-images/vn-cat-tien-01.jpg', 'Nam Cát Tiên Rừng Xanh 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391160/tour-images/vn-tri-an-01.jpg', 'Nam Cát Tiên Rừng Xanh 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391160/tour-images/vn-tri-an-01.jpg', 'Hồ Trị An 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391154/tour-images/vn-cat-tien-01.jpg', 'Hồ Trị An 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/v1796391315/tour-images/vn-binh-ba-01.jpg', 'Nha Trang - Bình Ba 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-nha-trang-01.jpg', 'Nha Trang - Bình Ba 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-hoi-an-01.jpg', 'Hội An - Rừng Dừa Bảy Mẫu 1N'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-da-nang-01.jpg', 'Hội An - Rừng Dừa Bảy Mẫu 1N'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-hue-01.jpg', 'Huế - Lăng Cô 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-da-nang-01.jpg', 'Huế - Lăng Cô 2N1Đ'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-da-nang-01.jpg', 'Đà Nẵng - Sơn Trà 1N'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-hoi-an-01.jpg', 'Đà Nẵng - Sơn Trà 1N'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-da-lat-01.jpg', 'Đà Lạt - Đồi Chè Cầu Đất 1N'),
  ('https://res.cloudinary.com/ibk3z2nt/image/upload/tour-images/vn-moc-chau-01.jpg', 'Đà Lạt - Đồi Chè Cầu Đất 1N')
) AS v(url, name)
JOIN tours t ON t.tour_name = v.name;

-- destinations: replace seed mappings with 1-3 relevant real destinations.
DELETE FROM tour_destinations
WHERE tour_id IN (SELECT tour_id FROM tours WHERE tour_name IN (
  'Vịnh Hạ Long Ngọc Đảo 2N1Đ',
  'Hạ Long - Lan Hạ 3N2Đ',
  'Cát Bà Đảo Xanh 2N1Đ',
  'Ninh Bình - Tràng An 2N1Đ',
  'Sa Pa - Fansipan 3N2Đ',
  'Sa Pa - Tả Van 2N1Đ',
  'Hà Giang - Đồng Văn 3N2Đ',
  'Hà Giang - Mã Pí Lèng 4N3Đ',
  'Mộc Châu - Mai Châu 3N2Đ',
  'Mù Cang Chải Sắc Vàng 3N2Đ',
  'Ba Bể - Bản Giốc 4N3Đ',
  'Hà Nội Trọn Vẹn 1N',
  'Đà Nẵng - Hội An 3N2Đ',
  'Đà Nẵng - Bà Nà Hills Kỳ Quan 2N1Đ',
  'Hội An - Cù Lao Chàm 3N2Đ',
  'Huế - Đại Nội 2N1Đ',
  'Huế - Phong Nha 3N2Đ',
  'Phong Nha - Thiên Đường 2N1Đ',
  'Quy Nhơn - Kỳ Co 3N2Đ',
  'Phú Yên - Gành Đá Đĩa 3N2Đ',
  'Lý Sơn Ngọc Đảo 2N1Đ',
  'Nha Trang - Hòn Mun 4N3Đ',
  'Nha Trang - Vinpearl 3N2Đ',
  'Ninh Thuận - Vĩnh Hy 3N2Đ',
  'Đà Lạt Mây Phủ 3N2Đ',
  'Đà Lạt - Tà Đùng 3N2Đ',
  'Buôn Ma Thuột - Hồ Lak 3N2Đ',
  'Pleiku - Biển Hồ 3N2Đ',
  'Măng Đen Cao Nguyên 3N2Đ',
  'Mũi Né Cát Bay 2N1Đ',
  'Phú Quốc Bãi Sao 4N3Đ',
  'Phú Quốc Hòn Thơm 4N3Đ',
  'Côn Đảo Thiên Đường 3N2Đ',
  'Vũng Tàu - Long Hải 2N1Đ',
  'Cần Giờ Rừng Ngập Mặn 1N',
  'Tây Ninh - Núi Bà Đen 1N',
  'Mỹ Tho - Bến Tre 2N1Đ',
  'Cần Thơ - Chợ Nổi Cái Răng Sông Hậu 2N1Đ',
  'An Giang - Châu Đốc 2N1Đ',
  'Đồng Tháp - Tràm Chim 2N1Đ',
  'Cà Mau - Đất Mũi 3N2Đ',
  'Bạc Liêu - Sóc Trăng 2N1Đ',
  'Bình Hưng Biển Xanh 2N1Đ',
  'Nam Cát Tiên Rừng Xanh 2N1Đ',
  'Hồ Trị An 2N1Đ',
  'Nha Trang - Bình Ba 2N1Đ',
  'Hội An - Rừng Dừa Bảy Mẫu 1N',
  'Huế - Lăng Cô 2N1Đ',
  'Đà Nẵng - Sơn Trà 1N',
  'Đà Lạt - Đồi Chè Cầu Đất 1N'
  ));

INSERT INTO tour_destinations (tour_id, destination_id)
SELECT t.tour_id, d.destination_id
FROM (VALUES
  ('Vịnh Hạ Long Ngọc Đảo 2N1Đ', 'Hang Sửng Sốt'),
  ('Vịnh Hạ Long Ngọc Đảo 2N1Đ', 'Vịnh Lan Hạ'),
  ('Hạ Long - Lan Hạ 3N2Đ', 'Vịnh Lan Hạ'),
  ('Hạ Long - Lan Hạ 3N2Đ', 'Đảo Cát Bà'),
  ('Cát Bà Đảo Xanh 2N1Đ', 'Đảo Cát Bà'),
  ('Cát Bà Đảo Xanh 2N1Đ', 'Vịnh Lan Hạ'),
  ('Ninh Bình - Tràng An 2N1Đ', 'Chùa Bái Đính'),
  ('Sa Pa - Fansipan 3N2Đ', 'Thị trấn Sa Pa'),
  ('Sa Pa - Tả Van 2N1Đ', 'Thung lũng Tả Van'),
  ('Sa Pa - Tả Van 2N1Đ', 'Thị trấn Sa Pa'),
  ('Hà Giang - Đồng Văn 3N2Đ', 'Phố cổ Đồng Văn'),
  ('Hà Giang - Đồng Văn 3N2Đ', 'Đèo Mã Pí Lèng'),
  ('Hà Giang - Mã Pí Lèng 4N3Đ', 'Đèo Mã Pí Lèng'),
  ('Hà Giang - Mã Pí Lèng 4N3Đ', 'Phố cổ Đồng Văn'),
  ('Mộc Châu - Mai Châu 3N2Đ', 'Đồi chè Mộc Châu'),
  ('Mù Cang Chải Sắc Vàng 3N2Đ', 'Ruộng bậc thang Mù Cang Chải'),
  ('Ba Bể - Bản Giốc 4N3Đ', 'Hồ Ba Bể'),
  ('Ba Bể - Bản Giốc 4N3Đ', 'Thác Bản Giốc'),
  ('Hà Nội Trọn Vẹn 1N', 'Hồ Hoàn Kiếm'),
  ('Đà Nẵng - Hội An 3N2Đ', 'Chùa Cầu Hội An'),
  ('Đà Nẵng - Hội An 3N2Đ', 'Bán đảo Sơn Trà'),
  ('Đà Nẵng - Bà Nà Hills Kỳ Quan 2N1Đ', 'Bán đảo Sơn Trà'),
  ('Hội An - Cù Lao Chàm 3N2Đ', 'Đảo Cù Lao Chàm'),
  ('Hội An - Cù Lao Chàm 3N2Đ', 'Chùa Cầu Hội An'),
  ('Huế - Đại Nội 2N1Đ', 'Đại Nội Huế'),
  ('Huế - Phong Nha 3N2Đ', 'Hang Phong Nha'),
  ('Huế - Phong Nha 3N2Đ', 'Hang Thiên Đường'),
  ('Phong Nha - Thiên Đường 2N1Đ', 'Hang Thiên Đường'),
  ('Phong Nha - Thiên Đường 2N1Đ', 'Hang Phong Nha'),
  ('Quy Nhơn - Kỳ Co 3N2Đ', 'Kỳ Co - Eo Gió'),
  ('Phú Yên - Gành Đá Đĩa 3N2Đ', 'Gành Đá Đĩa'),
  ('Lý Sơn Ngọc Đảo 2N1Đ', 'Đảo Lý Sơn'),
  ('Nha Trang - Hòn Mun 4N3Đ', 'Hòn Mun'),
  ('Nha Trang - Vinpearl 3N2Đ', 'Vinpearl Land Nha Trang'),
  ('Nha Trang - Vinpearl 3N2Đ', 'Hòn Mun'),
  ('Ninh Thuận - Vĩnh Hy 3N2Đ', 'Vịnh Vĩnh Hy'),
  ('Đà Lạt Mây Phủ 3N2Đ', 'Hồ Tuyền Lâm'),
  ('Đà Lạt - Tà Đùng 3N2Đ', 'Hồ Tà Đùng'),
  ('Buôn Ma Thuột - Hồ Lak 3N2Đ', 'Hồ Lak'),
  ('Pleiku - Biển Hồ 3N2Đ', 'Biển Hồ Pleiku'),
  ('Măng Đen Cao Nguyên 3N2Đ', 'Măng Đen'),
  ('Mũi Né Cát Bay 2N1Đ', 'Biển Bình Hưng'),
  ('Phú Quốc Bãi Sao 4N3Đ', 'Bãi Sao Phú Quốc'),
  ('Phú Quốc Hòn Thơm 4N3Đ', 'Đảo Hòn Thơm'),
  ('Phú Quốc Hòn Thơm 4N3Đ', 'Bãi Sao Phú Quốc'),
  ('Côn Đảo Thiên Đường 3N2Đ', 'Vịnh Côn Đảo'),
  ('Vũng Tàu - Long Hải 2N1Đ', 'Bãi Trước Vũng Tàu'),
  ('Cần Giờ Rừng Ngập Mặn 1N', 'Rừng ngập mặn Cần Giờ'),
  ('Tây Ninh - Núi Bà Đen 1N', 'Núi Bà Đen'),
  ('Mỹ Tho - Bến Tre 2N1Đ', 'Vườn dừa Bến Tre'),
  ('Cần Thơ - Chợ Nổi Cái Răng Sông Hậu 2N1Đ', 'Bến Ninh Kiều'),
  ('An Giang - Châu Đốc 2N1Đ', 'Chợ Châu Đốc'),
  ('Đồng Tháp - Tràm Chim 2N1Đ', 'Tràm Chim'),
  ('Cà Mau - Đất Mũi 3N2Đ', 'Mũi Cà Mau'),
  ('Bạc Liêu - Sóc Trăng 2N1Đ', 'Nhà hát Bạc Liêu'),
  ('Bình Hưng Biển Xanh 2N1Đ', 'Biển Bình Hưng'),
  ('Nam Cát Tiên Rừng Xanh 2N1Đ', 'Vườn quốc gia Nam Cát Tiên'),
  ('Hồ Trị An 2N1Đ', 'Hồ Trị An'),
  ('Nha Trang - Bình Ba 2N1Đ', 'Đảo Bình Ba'),
  ('Hội An - Rừng Dừa Bảy Mẫu 1N', 'Rừng dừa Bảy Mẫu'),
  ('Huế - Lăng Cô 2N1Đ', 'Lăng Cô'),
  ('Đà Nẵng - Sơn Trà 1N', 'Chùa Linh Ứng'),
  ('Đà Lạt - Đồi Chè Cầu Đất 1N', 'Làng hoa Đà Lạt')
) AS v(name, destination)
JOIN tours t ON t.tour_name = v.name
JOIN tourist_destinations d ON d.destination_name = v.destination
ON CONFLICT DO NOTHING;

-- Demo notifications for the signed-in customer (idempotent by fixed event ids).
INSERT INTO inapp_notifications
    (recipient_id, event_id, event_type, title, message, resource_type, resource_id,
     read_at, created_at, recipient_scope)
SELECT a.account_id, v.event_id::uuid, v.event_type, v.title, v.message,
       v.resource_type,
       CASE WHEN v.resource_type = 'ACCOUNT' THEN a.account_id ELSE b.booking_id END,
       v.read_at, v.created_at, 'OWNER'
FROM (VALUES
    ('11111111-1111-4111-8111-111111111101', 'DEPARTURE_REMINDER', 'Upcoming tour departure',
     'Hội An - Đà Nẵng Cổ Kính is coming up. Review your meeting point and traveler details.',
     'BOOKING', 'BK-DEMO-0004', NULL::timestamptz, now() - interval '3 hours'),
    ('11111111-1111-4111-8111-111111111102', 'PAYMENT_SUCCEEDED', 'Payment received',
     'We received ₫7,722,000 for Quy Nhơn - Kỳ Co Eo Gió. Your booking is confirmed.',
     'BOOKING', 'BK-DEMO-0012', NULL::timestamptz, now() - interval '1 day'),
    ('11111111-1111-4111-8111-111111111103', 'BOOKING_CONFIRMED', 'Booking confirmed',
     'Hội An - Đà Nẵng Cổ Kính is confirmed. Your seats are secured.',
     'BOOKING', 'BK-DEMO-0004', NULL::timestamptz, now() - interval '3 days'),
    ('11111111-1111-4111-8111-111111111104', 'BOOKING_CREATED', 'Booking created',
     'Hạ Long Di Sản 2N1Đ is reserved. Complete payment before the hold expires.',
     'BOOKING', 'BK-DEMO-0015', now() - interval '6 days', now() - interval '6 days'),
    ('11111111-1111-4111-8111-111111111105', 'BOOKING_CANCELLED', 'Booking cancelled',
     'Vũng Tàu - Long Sơn Cuối Tuần was cancelled. Our travel desk can help you rebook.',
     'BOOKING', 'BK-DEMO-0009', now() - interval '8 days', now() - interval '8 days'),
    ('11111111-1111-4111-8111-111111111106', 'PAYMENT_SUCCEEDED', 'Payment received',
     'We received ₫4,580,000 for Cần Thơ - Chợ Nổi Cái Răng. Thank you for travelling with Hành Trình.',
     'BOOKING', 'BK-DEMO-0006', now() - interval '18 days', now() - interval '18 days')
) AS v(event_id, event_type, title, message, resource_type, booking_code, read_at, created_at)
JOIN accounts a ON a.username = 'demo_user3'
LEFT JOIN bookings b ON b.booking_code = v.booking_code AND b.account_id = a.account_id
ON CONFLICT (event_id, recipient_id) DO NOTHING;

COMMIT;
