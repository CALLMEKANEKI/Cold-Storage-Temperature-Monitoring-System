package com.coldstorage.server.repository;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

public interface AlertRepository {

    enum Type {
        HIGH_TEMP,
        LOW_TEMP,
        SENSOR_OFFLINE,
        DATA_ANOMALY,
        HUMIDITY_HIGH,
        HUMIDITY_LOW,
        DOOR_OPEN
    }

    enum Severity {
        WARNING,
        CRITICAL
    }

    /** Lý do của DATA_ANOMALY (cột alerts.reason). */
    enum Reason {
        OUT_OF_RANGE,
        INVALID_VALUE,
        SPIKE
    }

    record NewAlert(
        String sensorId,
        Type type,
        Severity severity,
        String message,
        BigDecimal value,
        BigDecimal threshold,
        Instant raisedAt,
        Reason reason
    ) {

        public NewAlert(
            String sensorId,
            Type type,
            Severity severity,
            String message,
            BigDecimal value,
            BigDecimal threshold,
            Instant raisedAt
        ) {
            this(sensorId, type, severity, message,
                value, threshold, raisedAt, null);
        }
    }

    Optional<Map<String, Object>> raise(
        NewAlert alert
    ) throws SQLException;

    Optional<Map<String, Object>> resolveOpen(
        String sensorId,
        Type type,
        Instant resolvedAt
    ) throws SQLException;
}
