-- V2: dữ liệu demo (chỉ dùng local/demo, KHÔNG dùng token này khi deploy thật)
-- Tài khoản người dùng KHÔNG seed ở đây: server tạo admin lúc khởi động
-- từ biến môi trường ADMIN_USERNAME / ADMIN_PASSWORD nếu bảng users đang trống (mật khẩu băm BCrypt).

INSERT INTO sensors (id, name, location, auth_token) VALUES
    ('S-001', 'Kho đông A - Cảm biến 1', 'Kho đông A, góc trái',   'demo-token-s001'),
    ('S-002', 'Kho đông A - Cảm biến 2', 'Kho đông A, góc phải',   'demo-token-s002'),
    ('S-003', 'Kho đông B - Cảm biến 1', 'Kho đông B, cửa ra vào', 'demo-token-s003'),
    ('S-004', 'Kho mát - Cảm biến 1',    'Kho mát, giữa kho',      'demo-token-s004'),
    ('S-005', 'Kho mát - Cảm biến 2',    'Kho mát, gần cửa',       'demo-token-s005');

INSERT INTO thresholds (sensor_id, min_temp, max_temp) VALUES
    ('S-001', -25.00, -15.00),
    ('S-002', -25.00, -15.00),
    ('S-003', -25.00, -15.00),
    ('S-004',   0.00,   8.00),
    ('S-005',   0.00,   8.00);
