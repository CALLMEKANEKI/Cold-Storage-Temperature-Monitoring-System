# Thiết kế cơ sở dữ liệu (PostgreSQL)

> **Version 1.0 – ĐÃ CHỐT (18/12/2026).** Mọi thay đổi phải qua PR kèm migration mới (`V3__...`), Lead duyệt và báo cả nhóm.
> Migration: `server/src/main/resources/db/migration/V1__init_schema.sql`, `V2__seed_demo_data.sql` (Flyway).

## 1. Quy ước

| Mục | Quy ước |
|---|---|
| Phiên bản | PostgreSQL 16 (Docker image `postgres:16`), tối thiểu 14 |
| Đặt tên | Bảng và cột `snake_case`; JSON trong API dùng `camelCase` |
| Thời gian | `TIMESTAMPTZ`, lưu UTC |
| Số đo | `NUMERIC(5,2)` (nhiệt độ, độ ẩm); dùng `BigDecimal` trong Java, không dùng `float` |
| Khóa sensor | `VARCHAR(32)` dạng `S-001` (khóa nghiệp vụ, trùng `sensorId` trong giao thức) |
| Biến môi trường | `POSTGRES_DB=coldstorage`, `POSTGRES_USER=coldstorage`, `POSTGRES_PASSWORD`, `POSTGRES_PORT=5432` |
| JDBC URL | `jdbc:postgresql://localhost:5432/coldstorage` |

## 2. ERD

```mermaid
erDiagram
    SENSORS  ||--|| THRESHOLDS : "có"
    SENSORS  ||--o{ READINGS   : "sinh ra"
    SENSORS  ||--o{ ALERTS     : "kích hoạt"
    USERS    ||--o{ THRESHOLDS : "updated_by"
    USERS    ||--o{ ALERTS     : "acknowledged_by"

    USERS {
        bigint id PK
        varchar username UK
        varchar password_hash
        varchar role "ADMIN | VIEWER"
    }
    SENSORS {
        varchar id PK "S-001"
        varchar name
        varchar location
        varchar auth_token
        varchar status "ONLINE | OFFLINE"
        boolean enabled
        timestamptz last_seen_at
    }
    THRESHOLDS {
        varchar sensor_id PK, FK
        numeric min_temp
        numeric max_temp
        smallint breach_count
        numeric hysteresis
    }
    READINGS {
        bigint id PK
        varchar sensor_id FK
        numeric temperature
        numeric humidity
        boolean door_open
        timestamptz measured_at
        timestamptz received_at
    }
    ALERTS {
        bigint id PK
        varchar sensor_id FK
        varchar type
        varchar severity
        varchar status
        varchar reason
        numeric value
        numeric threshold
        timestamptz raised_at
    }
```

## 3. Mô tả bảng

| Bảng | Vai trò | Ghi chú |
|---|---|---|
| `users` | Tài khoản web dashboard | `role`: `ADMIN` (toàn quyền) hoặc `VIEWER` (chỉ xem). `password_hash` là BCrypt |
| `sensors` | Danh sách cảm biến | `auth_token` dùng cho `AUTH` qua TCP. Đồ án lưu plain text; hệ thống thật phải băm. `status`/`last_seen_at` do server cập nhật theo phiên TCP |
| `sensors` (cột `backup_of`) | Từ V4: nếu có giá trị, sensor này là bản dự phòng của sensor chính có id đó (xem `ARCHITECTURE.md` mục 5c) | |
| `thresholds` | Ngưỡng theo từng sensor (1-1) | Mặc định `-25 … -15`, `breach_count = 2`, `hysteresis = 0.5`. Ràng buộc `min_temp < max_temp` |
| `readings` | Số đo | `UNIQUE (sensor_id, measured_at)`: chống ghi trùng. Ghi bằng `INSERT ... ON CONFLICT DO NOTHING` |
| `alerts` | Cảnh báo | Vòng đời `ACTIVE → ACKNOWLEDGED → RESOLVED` (xem `PROTOCOL.md` mục 9). `reason` chỉ dùng cho `DATA_ANOMALY` |

## 4. Ràng buộc quan trọng cho BE

- **Một cảnh báo mở cho mỗi (sensor, loại):** index duy nhất từng phần `uq_alerts_open_state` áp dụng cho `HIGH_TEMP`, `LOW_TEMP`, `SENSOR_OFFLINE`, `HUMIDITY_HIGH`, `HUMIDITY_LOW`, `DOOR_OPEN` (từ migration V3) khi `status <> 'RESOLVED'`. Nếu `INSERT` bị `unique_violation` (SQLSTATE `23505`), nghĩa là đã có cảnh báo mở: bỏ qua, **không** coi là lỗi.
- `DATA_ANOMALY` không bị ràng buộc trên; giới hạn 1 cảnh báo/sensor/60 giây xử lý ở tầng ứng dụng.
- Xóa sensor sẽ xóa theo `readings`, `alerts`, `thresholds` (`ON DELETE CASCADE`).

## 5. Truy vấn mẫu

Số đo mới nhất của mỗi sensor:

```sql
SELECT DISTINCT ON (sensor_id) sensor_id, temperature, humidity, door_open, measured_at
FROM readings
ORDER BY sensor_id, measured_at DESC;
```

Gom nhóm 5 phút cho biểu đồ (PostgreSQL 14+):

```sql
SELECT date_bin('5 minutes', measured_at, TIMESTAMPTZ '2000-01-01') AS ts,
       avg(temperature) AS temperature,
       min(temperature) AS min_temp,
       max(temperature) AS max_temp,
       avg(humidity)    AS humidity,
       count(*)         AS count
FROM readings
WHERE sensor_id = 'S-001' AND measured_at >= :from AND measured_at < :to
GROUP BY 1
ORDER BY 1;
```

Số cảnh báo đang mở theo sensor:

```sql
SELECT sensor_id, count(*) FROM alerts WHERE status <> 'RESOLVED' GROUP BY sensor_id;
```

## 6. Dữ liệu khởi tạo

- `V2__seed_demo_data.sql` tạo 5 sensor `S-001 … S-005` (3 kho đông ngưỡng `-25 … -15`, 2 kho mát ngưỡng `0 … 8`) với token `demo-token-s001 … s005`. Chỉ dùng local/demo.
- **Tài khoản web:** server tạo admin khi khởi động nếu bảng `users` trống, lấy từ `ADMIN_USERNAME`, `ADMIN_PASSWORD` (băm BCrypt). Có thể tạo thêm `viewer` bằng cùng cơ chế (`VIEWER_USERNAME`, `VIEWER_PASSWORD`).

## 7. Lịch sử thay đổi

| Version | Ngày | Nội dung |
|---|---|---|
| 1.0 | 18/12/2026 | Bản đầu tiên, đã chốt |
