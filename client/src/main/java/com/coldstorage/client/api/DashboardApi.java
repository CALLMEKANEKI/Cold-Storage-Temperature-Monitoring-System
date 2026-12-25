package com.coldstorage.client.api;

import com.coldstorage.client.model.*;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;

/**
 * Hợp đồng dữ liệu của client, khớp 100% docs/API.md.
 * Hai bản triển khai: {@link FakeDashboardApi} (mặc định khi tick "Dùng dữ liệu giả")
 * và HttpDashboardApi (F5, nối server thật bằng REST + WebSocket).
 */
public interface DashboardApi extends AutoCloseable {
    LoginResponse login(String username, String password);

    User me();

    List<Sensor> sensors();

    Sensor sensor(String sensorId);

    ReadingHistory readings(String sensorId, Instant from, Instant to, String interval);

    ThresholdDetail threshold(String sensorId);

    ThresholdDetail updateThreshold(String sensorId, UpdateThresholdRequest request);

    Page<Alert> alerts(String status, String type, String sensorId, Instant from, Instant to, int page, int size);

    Alert acknowledge(long alertId);

    DashboardSummary summary();

    /** Đăng ký nghe sự kiện realtime: reading.new, sensor.status, alert.raised, alert.updated. */
    void setOnReadingNew(Consumer<RealtimeEvents.ReadingNew> handler);

    void setOnSensorStatus(Consumer<RealtimeEvents.SensorStatus> handler);

    void setOnAlertRaised(Consumer<Alert> handler);

    void setOnAlertUpdated(Consumer<Alert> handler);

    void startRealtime();

    void stopRealtime();

    @Override
    default void close() {
        stopRealtime();
    }
}
