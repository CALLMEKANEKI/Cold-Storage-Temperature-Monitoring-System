-- V3: thêm 3 loại cảnh báo môi trường: độ ẩm cao/thấp và cửa mở quá lâu.
-- Tên ràng buộc alerts_type_check do PostgreSQL tự đặt từ CREATE TABLE ở V1.

ALTER TABLE alerts DROP CONSTRAINT alerts_type_check;
ALTER TABLE alerts ADD CONSTRAINT alerts_type_check
    CHECK (type IN ('HIGH_TEMP', 'LOW_TEMP', 'SENSOR_OFFLINE', 'DATA_ANOMALY',
                    'HUMIDITY_HIGH', 'HUMIDITY_LOW', 'DOOR_OPEN'));

-- Mỗi (sensor, loại) chỉ có tối đa 1 cảnh báo đang mở; các loại mới cũng tuân theo.
DROP INDEX uq_alerts_open_state;
CREATE UNIQUE INDEX uq_alerts_open_state
    ON alerts (sensor_id, type)
    WHERE status <> 'RESOLVED'
      AND type IN ('HIGH_TEMP', 'LOW_TEMP', 'SENSOR_OFFLINE', 'HUMIDITY_HIGH', 'HUMIDITY_LOW', 'DOOR_OPEN');
