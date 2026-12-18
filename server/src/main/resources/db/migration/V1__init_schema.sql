-- V1: schema khởi tạo. Xem docs/DB_SCHEMA.md
-- Yêu cầu PostgreSQL 14+ (dùng postgres:16 trong docker-compose)

CREATE TABLE users (
    id            BIGSERIAL PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    role          VARCHAR(10)  NOT NULL CHECK (role IN ('ADMIN', 'VIEWER')),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE sensors (
    id           VARCHAR(32)  PRIMARY KEY,
    name         VARCHAR(100) NOT NULL,
    location     VARCHAR(200),
    auth_token   VARCHAR(100) NOT NULL,
    status       VARCHAR(10)  NOT NULL DEFAULT 'OFFLINE' CHECK (status IN ('ONLINE', 'OFFLINE')),
    enabled      BOOLEAN      NOT NULL DEFAULT TRUE,
    last_seen_at TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE thresholds (
    sensor_id    VARCHAR(32)  PRIMARY KEY REFERENCES sensors (id) ON DELETE CASCADE,
    min_temp     NUMERIC(5,2) NOT NULL DEFAULT -25.00,
    max_temp     NUMERIC(5,2) NOT NULL DEFAULT -15.00,
    breach_count SMALLINT     NOT NULL DEFAULT 2 CHECK (breach_count BETWEEN 1 AND 10),
    hysteresis   NUMERIC(3,1) NOT NULL DEFAULT 0.5 CHECK (hysteresis >= 0),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by   BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_thresholds_range CHECK (min_temp < max_temp)
);

CREATE TABLE readings (
    id          BIGSERIAL PRIMARY KEY,
    sensor_id   VARCHAR(32)  NOT NULL REFERENCES sensors (id) ON DELETE CASCADE,
    temperature NUMERIC(5,2) NOT NULL,
    humidity    NUMERIC(5,2),
    door_open   BOOLEAN      NOT NULL DEFAULT FALSE,
    measured_at TIMESTAMPTZ  NOT NULL,
    received_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_readings_sensor_time UNIQUE (sensor_id, measured_at)
);
CREATE INDEX idx_readings_time ON readings (measured_at DESC);

CREATE TABLE alerts (
    id              BIGSERIAL PRIMARY KEY,
    sensor_id       VARCHAR(32)  NOT NULL REFERENCES sensors (id) ON DELETE CASCADE,
    type            VARCHAR(20)  NOT NULL CHECK (type IN ('HIGH_TEMP', 'LOW_TEMP', 'SENSOR_OFFLINE', 'DATA_ANOMALY')),
    severity        VARCHAR(10)  NOT NULL CHECK (severity IN ('INFO', 'WARNING', 'CRITICAL')),
    status          VARCHAR(15)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'ACKNOWLEDGED', 'RESOLVED')),
    message         VARCHAR(300) NOT NULL,
    reason          VARCHAR(32),
    value           NUMERIC(8,2),
    threshold       NUMERIC(8,2),
    raised_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    acknowledged_at TIMESTAMPTZ,
    acknowledged_by BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    resolved_at     TIMESTAMPTZ
);

-- Mỗi (sensor, loại) chỉ có tối đa 1 cảnh báo đang mở. Chặn trùng khi nhiều thread cùng sinh cảnh báo.
-- DATA_ANOMALY là sự kiện rời rạc nên không nằm trong ràng buộc này.
CREATE UNIQUE INDEX uq_alerts_open_state
    ON alerts (sensor_id, type)
    WHERE status <> 'RESOLVED' AND type IN ('HIGH_TEMP', 'LOW_TEMP', 'SENSOR_OFFLINE');

CREATE INDEX idx_alerts_status_time ON alerts (status, raised_at DESC);
CREATE INDEX idx_alerts_sensor_time ON alerts (sensor_id, raised_at DESC);
