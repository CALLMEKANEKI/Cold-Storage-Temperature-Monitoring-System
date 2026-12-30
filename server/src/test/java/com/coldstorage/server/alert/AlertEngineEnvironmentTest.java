package com.coldstorage.server.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.coldstorage.server.alert.AlertEngine.EnvironmentRules;
import com.coldstorage.server.repository.AlertRepository;
import com.coldstorage.server.repository.AlertRepository.NewAlert;
import com.coldstorage.server.repository.AlertRepository.Type;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Cảnh báo môi trường: độ ẩm cao/thấp và cửa mở quá lâu (không cần cơ sở dữ liệu). */
class AlertEngineEnvironmentTest {

    private static final String SENSOR = "S-001";
    private static final Instant START = Instant.parse("2026-12-30T08:00:00Z");

    private final List<NewAlert> raised = new ArrayList<>();
    private final List<String> resolved = new ArrayList<>();
    private final Set<String> open = new HashSet<>();
    private AlertEngine engine;
    private Instant now;

    @BeforeEach
    void setUp() {
        AlertRepository repository = new AlertRepository() {
            @Override
            public Optional<Map<String, Object>> raise(NewAlert alert) {
                if (!open.add(alert.sensorId() + alert.type())) {
                    return Optional.empty();
                }
                raised.add(alert);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("id", (long) raised.size());
                data.put("type", alert.type().name());
                return Optional.of(data);
            }

            @Override
            public Optional<Map<String, Object>> resolveOpen(String sensorId, Type type, Instant at) {
                if (!open.remove(sensorId + type)) {
                    return Optional.empty();
                }
                resolved.add(type.name());
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("type", type.name());
                return Optional.of(data);
            }
        };
        engine = new AlertEngine(
            sensorId -> Optional.empty(),
            repository,
            (event, data) -> { },
            new EnvironmentRules(new BigDecimal("85"), new BigDecimal("30"), 60));
        now = START;
    }

    private void env(String humidity, boolean door) throws SQLException {
        now = now.plusSeconds(2);
        engine.onEnvironment(SENSOR, humidity == null ? null : new BigDecimal(humidity), door, now, now);
    }

    @Test
    void normalHumidityAndClosedDoorRaiseNothing() throws SQLException {
        for (int i = 0; i < 20; i++) {
            env("60.0", false);
        }
        assertTrue(raised.isEmpty());
    }

    @Test
    void highHumidityRaisesOnceThenResolvesBelowHysteresis() throws SQLException {
        env("90.0", false);
        env("91.0", false);
        assertEquals(1, raised.size());
        assertEquals(Type.HUMIDITY_HIGH, raised.get(0).type());
        assertEquals(AlertRepository.Severity.WARNING, raised.get(0).severity());
        env("84.0", false); // trong biên trễ 2 %, chưa đóng
        assertTrue(resolved.isEmpty());
        env("82.0", false);
        assertEquals(List.of("HUMIDITY_HIGH"), resolved);
    }

    @Test
    void veryHighHumidityIsCritical() throws SQLException {
        env("96.0", false);
        assertEquals(AlertRepository.Severity.CRITICAL, raised.get(0).severity());
    }

    @Test
    void lowHumidityRaisesAndResolves() throws SQLException {
        env("20.0", false);
        assertEquals(Type.HUMIDITY_LOW, raised.get(0).type());
        env("33.0", false);
        assertEquals(List.of("HUMIDITY_LOW"), resolved);
    }

    @Test
    void missingHumidityIsIgnored() throws SQLException {
        env(null, false);
        assertTrue(raised.isEmpty());
    }

    @Test
    void doorOpenShorterThanLimitRaisesNothing() throws SQLException {
        for (int i = 0; i < 20; i++) { // 40 giây
            env("60.0", true);
        }
        env("60.0", false);
        assertTrue(raised.isEmpty());
    }

    @Test
    void doorOpenLongerThanLimitRaisesOnceAndResolvesWhenClosed() throws SQLException {
        for (int i = 0; i < 40; i++) { // 80 giây
            env("60.0", true);
        }
        assertEquals(1, raised.size());
        assertEquals(Type.DOOR_OPEN, raised.get(0).type());
        env("60.0", false);
        assertEquals(List.of("DOOR_OPEN"), resolved);
    }

    @Test
    void closingTheDoorResetsTheTimer() throws SQLException {
        for (int i = 0; i < 20; i++) { // 40 giây
            env("60.0", true);
        }
        env("60.0", false);
        for (int i = 0; i < 20; i++) { // 40 giây nữa, tổng cộng dồn không được tính
            env("60.0", true);
        }
        assertTrue(raised.isEmpty());
    }

    @Test
    void oldReadingsAreNotEvaluated() throws SQLException {
        engine.onEnvironment(SENSOR, new BigDecimal("99"), false, START.minusSeconds(120), START);
        assertTrue(raised.isEmpty());
    }
}
