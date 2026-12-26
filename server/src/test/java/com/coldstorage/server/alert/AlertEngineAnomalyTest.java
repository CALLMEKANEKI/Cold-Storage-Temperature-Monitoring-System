package com.coldstorage.server.alert;

import com.coldstorage.server.repository.AlertRepository;
import com.coldstorage.server.repository.AlertRepository.NewAlert;
import com.coldstorage.server.repository.AlertRepository.Reason;
import com.coldstorage.server.repository.AlertRepository.Severity;
import com.coldstorage.server.repository.AlertRepository.Type;
import com.coldstorage.server.repository.ThresholdRepository;
import com.coldstorage.server.repository.ThresholdRepository.Threshold;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** T4: DATA_ANOMALY (OUT_OF_RANGE, INVALID_VALUE, SPIKE). */
class AlertEngineAnomalyTest {

    private static final String S1 = "S-001";
    private static final Instant START =
        Instant.parse("2026-12-27T08:00:00Z");

    private final List<NewAlert> raised = new ArrayList<>();
    private final List<String> events = new ArrayList<>();
    private AlertEngine engine;
    private Instant now;

    @BeforeEach
    void setUp() {

        ThresholdRepository thresholds =
            id -> Optional.of(
                new Threshold(
                    id,
                    new BigDecimal("-25"),
                    new BigDecimal("-15"),
                    2,
                    new BigDecimal("0.5")
                )
            );

        AlertRepository alerts = new AlertRepository() {

            private long nextId = 1;

            @Override
            public Optional<Map<String, Object>> raise(
                NewAlert alert
            ) {
                raised.add(alert);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("id", nextId++);
                data.put("type", alert.type().name());
                data.put("reason",
                    alert.reason() == null
                        ? null : alert.reason().name());
                return Optional.of(data);
            }

            @Override
            public Optional<Map<String, Object>> resolveOpen(
                String sensorId, Type type, Instant at
            ) {
                return Optional.empty();
            }
        };

        engine = new AlertEngine(
            thresholds,
            alerts,
            (event, data) -> events.add(event)
        );

        now = START;
    }

    @Test
    void vector5OutOfRangeRaisesWarningAnomaly()
        throws SQLException {

        engine.onDataAnomaly(
            S1, Reason.OUT_OF_RANGE, new BigDecimal("75"), now
        );

        assertEquals(1, raised.size());
        NewAlert a = raised.get(0);
        assertEquals(Type.DATA_ANOMALY, a.type());
        assertEquals(Severity.WARNING, a.severity());
        assertEquals(Reason.OUT_OF_RANGE, a.reason());
        assertEquals(new BigDecimal("75"), a.value());
        assertEquals(new BigDecimal("60"), a.threshold());
        assertEquals(List.of("alert.raised"), events);
    }

    @Test
    void invalidValueHasNoNumericValue()
        throws SQLException {

        engine.onDataAnomaly(S1, Reason.INVALID_VALUE, null, now);

        assertEquals(1, raised.size());
        assertEquals(Reason.INVALID_VALUE, raised.get(0).reason());
        assertNull(raised.get(0).value());
    }

    @Test
    void hugeValueIsNotStoredToAvoidNumericOverflow()
        throws SQLException {

        engine.onDataAnomaly(
            S1, Reason.OUT_OF_RANGE, new BigDecimal("1E+30"), now
        );

        assertEquals(1, raised.size());
        assertNull(raised.get(0).value());
        assertNull(raised.get(0).threshold());
    }

    @Test
    void spikeOverTenDegreesWithinSixtySecondsRaises()
        throws SQLException {

        reading("-18.0", 0);
        reading("-5.0", 5);

        assertEquals(1, raised.size());
        NewAlert a = raised.get(0);
        assertEquals(Reason.SPIKE, a.reason());
        assertEquals(Severity.WARNING, a.severity());
        assertEquals(new BigDecimal("-5.0"), a.value());
    }

    @Test
    void exactlyTenDegreesIsNotASpike() throws SQLException {

        reading("-18.0", 0);
        reading("-8.0", 5);

        assertTrue(
            raised.stream().noneMatch(a -> a.reason() == Reason.SPIKE)
        );
    }

    @Test
    void gapOverSixtySecondsIsNotASpike() throws SQLException {

        reading("-18.0", 0);
        reading("-5.0", 61 - 0);

        assertTrue(raised.isEmpty());
    }

    @Test
    void spikeIsRateLimitedToOnePerSixtySeconds()
        throws SQLException {

        reading("-18.0", 0);
        reading("-5.0", 2);    // spike -> alert
        reading("-18.0", 4);   // spike -> suppressed
        reading("-5.0", 6);    // spike -> suppressed

        assertEquals(1, raised.size());

        // out-of-range cũng dùng chung giới hạn
        engine.onDataAnomaly(
            S1, Reason.OUT_OF_RANGE, new BigDecimal("75"),
            START.plusSeconds(30)
        );
        assertEquals(1, raised.size());

        // sau 60s lại được phép
        engine.onDataAnomaly(
            S1, Reason.OUT_OF_RANGE, new BigDecimal("75"),
            START.plusSeconds(2 + 60)
        );
        assertEquals(2, raised.size());
    }

    @Test
    void outOfOrderReadingIsNotComparedAgainst()
        throws SQLException {

        reading("-18.0", 10);
        reading("-5.0", 5);   // cũ hơn số đo đã xử lý -> bỏ qua

        assertTrue(raised.isEmpty());
    }

    @Test
    void spikeDoesNotBreakHighTemperatureEvaluation()
        throws SQLException {

        // -18 -> -5: spike, và -5 > max -15 nên đếm vi phạm
        reading("-18.0", 0);
        reading("-5.0", 2);
        reading("-5.0", 4);

        assertEquals(
            java.util.Arrays.asList(Reason.SPIKE, null),
            raised.stream().map(NewAlert::reason).toList()
        );
        assertEquals(Type.HIGH_TEMP, raised.get(1).type());
    }

    private void reading(String temperature, int offsetSeconds)
        throws SQLException {

        now = START.plusSeconds(offsetSeconds);

        engine.onReading(
            S1, new BigDecimal(temperature), now, now
        );
    }
}
