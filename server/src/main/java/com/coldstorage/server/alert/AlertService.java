package com.coldstorage.server.alert;

import com.coldstorage.server.repository.AlertRepository;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;

public interface AlertService {

    void onSensorOnline(
        String sensorId,
        Instant occurredAt
    ) throws SQLException;

    void onSensorOffline(
        String sensorId,
        Instant occurredAt
    ) throws SQLException;

    default void onReading(
        String sensorId,
        BigDecimal temperature,
        Instant measuredAt,
        Instant receivedAt
    ) throws SQLException {
        // Optional reading evaluation.
    }

    /**
     * Số đo bị từ chối (OUT_OF_RANGE / INVALID_VALUE) -> sinh DATA_ANOMALY.
     * value có thể null (INVALID_VALUE hoặc số quá lớn).
     */
    default void onDataAnomaly(
        String sensorId,
        AlertRepository.Reason reason,
        BigDecimal value,
        Instant occurredAt
    ) throws SQLException {
        // Optional anomaly handling.
    }

    /**
     * Độ ẩm và trạng thái cửa của một số đo đã lưu -> HUMIDITY_HIGH, HUMIDITY_LOW, DOOR_OPEN.
     * humidity có thể null (sensor không gửi độ ẩm).
     */
    default void onEnvironment(
        String sensorId,
        BigDecimal humidity,
        boolean doorOpen,
        Instant measuredAt,
        Instant receivedAt
    ) throws SQLException {
        // Optional environment evaluation.
    }

    default void resetSensor(String sensorId) {
        // Optional state reset.
    }

    static AlertService noop() {

        return new AlertService() {

            @Override
            public void onSensorOnline(
                String sensorId,
                Instant occurredAt
            ) {
                // No alert processing.
            }

            @Override
            public void onSensorOffline(
                String sensorId,
                Instant occurredAt
            ) {
                // No alert processing.
            }
        };
    }
}
