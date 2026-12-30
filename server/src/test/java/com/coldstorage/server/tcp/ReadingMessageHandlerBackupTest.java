package com.coldstorage.server.tcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.coldstorage.server.alert.AlertService;
import com.coldstorage.server.protocol.MessageType;
import com.coldstorage.server.protocol.ProtocolMessage;
import com.coldstorage.server.repository.BackupLinkRepository;
import com.coldstorage.server.repository.ReadingRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Sensor dự phòng: thay sensor chính khi sensor chính OFFLINE, không tự sinh cảnh báo khi sensor chính còn ONLINE. */
class ReadingMessageHandlerBackupTest {

    private static final Instant NOW = Instant.parse("2026-12-30T08:00:00Z");

    private final List<String> saved = new ArrayList<>();
    private final List<String> evaluated = new ArrayList<>();
    private final Set<String> online = new HashSet<>();
    private ReadingMessageHandler handler;

    @BeforeEach
    void setUp() {
        ReadingRepository readings = (sensorId, t, h, door, measuredAt, receivedAt) -> {
            saved.add(sensorId);
            return true;
        };
        AlertService alerts = new AlertService() {
            @Override
            public void onSensorOnline(String sensorId, Instant at) {
            }

            @Override
            public void onSensorOffline(String sensorId, Instant at) {
            }

            @Override
            public void onReading(String sensorId, BigDecimal t, Instant measuredAt, Instant receivedAt) {
                evaluated.add(sensorId);
            }
        };
        BackupLinkRepository links = new BackupLinkRepository() {
            @Override
            public Optional<String> primaryOf(String sensorId) {
                return "S-001B".equals(sensorId) ? Optional.of("S-001") : Optional.empty();
            }

            @Override
            public boolean isOnline(String sensorId) {
                return online.contains(sensorId);
            }
        };
        handler = new ReadingMessageHandler(
            readings, Clock.fixed(NOW, ZoneOffset.UTC), alerts, (event, data) -> { }, links);
    }

    private void send(String sensorId) throws Exception {
        ObjectNode payload = new ObjectMapper().createObjectNode();
        payload.put("temperature", new BigDecimal("-18.5"));
        payload.put("humidity", new BigDecimal("60"));
        payload.put("doorOpen", false);
        handler.handle(sensorId, new ProtocolMessage(1, MessageType.SENSOR_DATA, "1", NOW, payload));
    }

    @Test
    void ordinarySensorIsStoredAndEvaluated() throws Exception {
        send("S-001");
        assertEquals(List.of("S-001"), saved);
        assertEquals(List.of("S-001"), evaluated);
    }

    @Test
    void backupIsOnlyStoredWhilePrimaryIsOnline() throws Exception {
        online.add("S-001");
        send("S-001B");
        assertEquals(List.of("S-001B"), saved);
        assertTrue(evaluated.isEmpty(), "sensor dự phòng không tự sinh cảnh báo");
    }

    @Test
    void backupStandsInForTheOfflinePrimary() throws Exception {
        send("S-001B");
        assertEquals(List.of("S-001B", "S-001"), saved, "số đo ghi cho cả sensor dự phòng và sensor chính");
        assertEquals(List.of("S-001"), evaluated, "cảnh báo được đánh giá cho sensor chính");
    }
}
