-- Sensor dự phòng cho S-001 đến S-005 (token demo-token-s001b ... demo-token-s005b).
-- CHỈ chạy tay khi demo sensor dự phòng, KHÔNG đưa vào migration của Flyway.
-- Chạy từ thư mục gốc repo, sau khi server bản mới đã khởi động (cột backup_of do migration V4 tạo):
--   docker cp deploy/seed-backup-sensors.sql coldstorage-postgres:/tmp/seed-backup-sensors.sql
--   docker exec coldstorage-postgres psql -U coldstorage -d coldstorage -f /tmp/seed-backup-sensors.sql
-- KHÔNG dùng Get-Content ... | docker exec trên PowerShell: tên sensor tiếng Việt sẽ bị lỗi font.
-- Dọn:  DELETE FROM sensors WHERE backup_of IS NOT NULL;  (thresholds, readings, alerts xóa theo)

INSERT INTO sensors (id, name, location, auth_token, backup_of)
SELECT p.id || 'B',
       'Dự phòng ' || p.id,
       p.location,
       'demo-token-' || lower(replace(p.id, '-', '')) || 'b',
       p.id
FROM sensors p
WHERE p.id IN ('S-001', 'S-002', 'S-003', 'S-004', 'S-005')
ON CONFLICT (id) DO NOTHING;

INSERT INTO thresholds (sensor_id, min_temp, max_temp)
SELECT b.id, t.min_temp, t.max_temp
FROM sensors b
JOIN thresholds t ON t.sensor_id = b.backup_of
WHERE b.backup_of IS NOT NULL
ON CONFLICT (sensor_id) DO NOTHING;
