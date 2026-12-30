package com.coldstorage.server.tcp;

import com.coldstorage.server.alert.AlertService;
import com.coldstorage.server.protocol.MessageType;
import com.coldstorage.server.protocol.ProtocolMessage;
import com.coldstorage.server.realtime.NoOpRealtimePublisher;
import com.coldstorage.server.realtime.RealtimePublisher;
import com.coldstorage.server.repository.BackupLinkRepository;
import com.coldstorage.server.repository.ReadingRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class ReadingMessageHandler
    implements ValidatedMessageHandler {

    private static final Logger LOGGER =
        LoggerFactory.getLogger(
            ReadingMessageHandler.class
        );

    private final ReadingRepository readingRepository;

    private final Clock clock;

    private final AlertService alertService;

    private final RealtimePublisher publisher;

    private final BackupLinkRepository backupLinks;

    /** Quan hệ sensor dự phòng hiếm khi đổi nên cache ngắn để không truy vấn DB cho mỗi số đo. */
    private static final long LINK_CACHE_SECONDS = 30;

    private final Map<String, CachedLink> linkCache =
        new ConcurrentHashMap<>();

    private record CachedLink(Optional<String> primary, Instant expiresAt) {
    }

    public ReadingMessageHandler(
        ReadingRepository readingRepository,
        Clock clock
    ) {

        this(
            readingRepository,
            clock,
            AlertService.noop(),
            new NoOpRealtimePublisher()
        );
    }

    public ReadingMessageHandler(
        ReadingRepository readingRepository,
        Clock clock,
        AlertService alertService
    ) {

        this(
            readingRepository,
            clock,
            alertService,
            new NoOpRealtimePublisher()
        );
    }

    public ReadingMessageHandler(
        ReadingRepository readingRepository,
        Clock clock,
        RealtimePublisher publisher
    ) {

        this(
            readingRepository,
            clock,
            AlertService.noop(),
            publisher
        );
    }

    public ReadingMessageHandler(
        ReadingRepository readingRepository,
        Clock clock,
        AlertService alertService,
        RealtimePublisher publisher
    ) {

        this(
            readingRepository,
            clock,
            alertService,
            publisher,
            BackupLinkRepository.none()
        );
    }

    public ReadingMessageHandler(
        ReadingRepository readingRepository,
        Clock clock,
        AlertService alertService,
        RealtimePublisher publisher,
        BackupLinkRepository backupLinks
    ) {

        this.backupLinks =
            Objects.requireNonNull(backupLinks);

        this.readingRepository =
            Objects.requireNonNull(readingRepository);

        this.clock =
            Objects.requireNonNull(clock);

        this.alertService =
            Objects.requireNonNull(alertService);

        this.publisher =
            Objects.requireNonNull(publisher);
    }

    @Override
    public void handle(
        String sensorId,
        ProtocolMessage message
    ) throws SQLException {

        if (message.type() == MessageType.HEARTBEAT) {
            return;
        }

        if (message.type() != MessageType.SENSOR_DATA) {
            return;
        }

        Instant receivedAt = clock.instant();

        JsonNode payload = message.payload();

        BigDecimal temperature =
            payload.path("temperature").decimalValue();

        BigDecimal humidity = payload.has("humidity")
            ? payload.path("humidity").decimalValue()
            : null;

        boolean doorOpen =
            payload.path("doorOpen").asBoolean(false);

        boolean saved = readingRepository.save(
            sensorId,
            temperature,
            humidity,
            doorOpen,
            message.ts(),
            receivedAt
        );

        if (!saved) {

            LOGGER.debug(
                "Skipping duplicate reading: sensor={}, measuredAt={}",
                sensorId,
                message.ts()
            );

            return;
        }

        publishReading(
            sensorId,
            temperature,
            humidity,
            doorOpen,
            message.ts()
        );

        Optional<String> primary = primaryOf(sensorId, receivedAt);

        if (primary.isPresent()) {

            // Sensor dự phòng không tự sinh cảnh báo: chỉ thay sensor chính khi sensor chính mất tín hiệu.
            relayForPrimary(
                primary.get(),
                sensorId,
                temperature,
                humidity,
                doorOpen,
                message.ts(),
                receivedAt
            );

            return;
        }

        evaluateAlerts(
            sensorId,
            temperature,
            humidity,
            doorOpen,
            message.ts(),
            receivedAt
        );
    }

    private Optional<String> primaryOf(
        String sensorId,
        Instant now
    ) {

        CachedLink cached = linkCache.get(sensorId);

        if (cached != null && now.isBefore(cached.expiresAt())) {
            return cached.primary();
        }

        try {

            Optional<String> primary =
                backupLinks.primaryOf(sensorId);

            linkCache.put(
                sensorId,
                new CachedLink(
                    primary,
                    now.plusSeconds(LINK_CACHE_SECONDS)
                )
            );

            return primary;

        } catch (SQLException | RuntimeException e) {

            LOGGER.error(
                "Failed to look up backup link for sensor {}",
                sensorId,
                e
            );

            return cached == null
                ? Optional.empty()
                : cached.primary();
        }
    }

    /** Sensor chính OFFLINE: ghi số đo của sensor dự phòng như số đo của sensor chính rồi đánh giá cảnh báo. */
    private void relayForPrimary(
        String primaryId,
        String backupId,
        BigDecimal temperature,
        BigDecimal humidity,
        boolean doorOpen,
        Instant measuredAt,
        Instant receivedAt
    ) {

        try {

            if (backupLinks.isOnline(primaryId)) {
                return;
            }

            boolean saved = readingRepository.save(
                primaryId,
                temperature,
                humidity,
                doorOpen,
                measuredAt,
                receivedAt
            );

            if (!saved) {
                return;
            }

            LOGGER.info(
                "Primary sensor {} is offline: using backup sensor {} (measuredAt={})",
                primaryId,
                backupId,
                measuredAt
            );

            publishReading(
                primaryId,
                temperature,
                humidity,
                doorOpen,
                measuredAt
            );

            evaluateAlerts(
                primaryId,
                temperature,
                humidity,
                doorOpen,
                measuredAt,
                receivedAt
            );

        } catch (SQLException | RuntimeException e) {

            LOGGER.error(
                "Failed to relay backup reading {} -> {}",
                backupId,
                primaryId,
                e
            );
        }
    }

    private void evaluateAlerts(
        String sensorId,
        BigDecimal temperature,
        BigDecimal humidity,
        boolean doorOpen,
        Instant measuredAt,
        Instant receivedAt
    ) {

        try {

            alertService.onReading(
                sensorId,
                temperature,
                measuredAt,
                receivedAt
            );

            alertService.onEnvironment(
                sensorId,
                humidity,
                doorOpen,
                measuredAt,
                receivedAt
            );

        } catch (SQLException | RuntimeException e) {

            // Reading đã lưu; lỗi của Alert Engine không được làm hỏng phiên sensor.
            LOGGER.error(
                "Failed to evaluate alerts for persisted reading: sensor={}, measuredAt={}",
                sensorId,
                measuredAt,
                e
            );
        }
    }

    private void publishReading(
        String sensorId,
        BigDecimal temperature,
        BigDecimal humidity,
        boolean doorOpen,
        Instant measuredAt
    ) {

        Map<String, Object> data =
            new LinkedHashMap<>();

        data.put("sensorId", sensorId);
        data.put("temperature", temperature);
        data.put("humidity", humidity);
        data.put("doorOpen", doorOpen);

        data.put(
            "measuredAt",
            measuredAt.toString()
        );

        try {

            publisher.publish(
                "reading.new",
                data
            );

        } catch (RuntimeException e) {

            LOGGER.error(
                "Failed to publish reading.new for sensor {}",
                sensorId,
                e
            );
        }
    }
}
