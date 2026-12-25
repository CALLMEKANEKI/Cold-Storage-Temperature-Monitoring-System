package com.coldstorage.client.api;

import static org.junit.jupiter.api.Assertions.*;
import com.coldstorage.client.model.*;
import java.time.Instant;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class FakeDashboardApiTest {
    @Test void loginAndStartRealtimeEmitsReading() throws Exception {
        try (var api = new FakeDashboardApi()) {
            var r = api.login("admin", "admin123");
            assertEquals("admin", r.user().username());
            CountDownLatch latch = new CountDownLatch(1);
            api.setOnReadingNew(ev -> { assertNotNull(ev.measuredAt()); latch.countDown(); });
            api.startRealtime();
            assertTrue(latch.await(10, TimeUnit.SECONDS), "phải nhận reading.new từ FakeDashboardApi");
        }
    }
    @Test void sensorsAlertsSummaryMatchApiContractShape() {
        try (var api = new FakeDashboardApi()) {
            assertEquals(5, api.sensors().size());
            var s = api.sensor("S-001");
            assertEquals(-25.0, s.threshold().minTemp()); assertEquals(-15.0, s.threshold().maxTemp());
            assertThrows(Exception.class, () -> api.sensor("NOPE"));
            var page = api.alerts("ACTIVE", null, null, null, null, 1, 50);
            assertTrue(page.total() >= 1); assertFalse(page.items().isEmpty());
            var both = api.alerts("ACTIVE,ACKNOWLEDGED", null, null, null, null, 1, 50);
            assertFalse(both.items().isEmpty(), "lọc nhiều status phải hoạt động (lỗi UI cảnh báo trống)");
            assertEquals(both.items().size(), both.total());
            var sum = api.summary();
            assertEquals(5, sum.sensorsTotal()); assertEquals(sum.sensorsOnline() + sum.sensorsOffline(), 5);
            var hist = api.readings("S-001", Instant.now().minusSeconds(600), Instant.now(), "1m");
            assertFalse(hist.points().isEmpty()); assertEquals("1m", hist.interval());
        }
    }
    @Test void acknowledgeAndThresholdValidation() {
        try (var api = new FakeDashboardApi()) {
            var before = api.alerts("ACTIVE", null, null, null, null, 1, 50).items().get(0);
            var acked = api.acknowledge(before.id());
            assertTrue(acked.status() == Alert.Status.ACKNOWLEDGED || acked.status() == Alert.Status.RESOLVED);
            assertThrows(IllegalArgumentException.class,
                () -> api.updateThreshold("S-001", new UpdateThresholdRequest(-10, -20, 2, 0.5)));
            var ok = api.updateThreshold("S-001", new UpdateThresholdRequest(-22, -16, 3, 0.5));
            assertEquals(-22.0, ok.minTemp()); assertEquals(3, ok.breachCount());
        }
    }
}
