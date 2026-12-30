-- V4: sensor dự phòng. Một sensor có thể là bản dự phòng của một sensor chính.
-- Khi sensor chính OFFLINE, số đo của sensor dự phòng được ghi và đánh giá cảnh báo như số đo của sensor chính.
ALTER TABLE sensors ADD COLUMN backup_of VARCHAR(32) REFERENCES sensors (id) ON DELETE SET NULL;
ALTER TABLE sensors ADD CONSTRAINT ck_sensors_backup_not_self CHECK (backup_of IS NULL OR backup_of <> id);
