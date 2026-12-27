package com.coldstorage.server.notify;

import com.coldstorage.server.realtime.RealtimePublisher;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelegramAlertPublisherTest {

    private static Map<String, Object> alert(
        String severity,
        String type
    ) {

        Map<String, Object> alert = new LinkedHashMap<>();

        alert.put("id", 12);
        alert.put("sensorId", "S-001");
        alert.put("type", type);
        alert.put("severity", severity);
        alert.put("status", "ACTIVE");
        alert.put("message", "S-001: -12.5°C vượt ngưỡng tối đa -15.0°C");
        alert.put("reason", null);
        alert.put("raisedAt", "2026-12-27T08:29:58Z");

        return alert;
    }

    private static final class RecordingPublisher
        implements RealtimePublisher {

        final List<String> events = new CopyOnWriteArrayList<>();

        @Override
        public void publish(String event, Object data) {
            events.add(event);
        }
    }

    @Test
    void sendsOnlyAlertRaisedAndStillForwardsEveryEvent()
        throws Exception {

        RecordingPublisher delegate = new RecordingPublisher();
        BlockingQueue<String> sent = new LinkedBlockingQueue<>();

        try (TelegramAlertPublisher publisher =
                 new TelegramAlertPublisher(
                     delegate,
                     sent::add,
                     TelegramConfig.Severity.WARNING
                 )) {

            publisher.publish("reading.new", Map.of("sensorId", "S-001"));
            publisher.publish("sensor.status", Map.of("status", "ONLINE"));
            publisher.publish("alert.updated", alert("WARNING", "HIGH_TEMP"));
            publisher.publish("alert.raised", alert("WARNING", "HIGH_TEMP"));

            String text = sent.poll(5, TimeUnit.SECONDS);

            assertTrue(text != null, "alert.raised must be sent");
            assertTrue(text.contains("WARNING"));
            assertTrue(text.contains("HIGH_TEMP"));
            assertTrue(text.contains("S-001"));
            assertTrue(text.contains("-12.5°C"));
            assertTrue(text.contains("#12"));

            // Chỉ một tin nhắn cho bốn sự kiện.
            assertNull(sent.poll(300, TimeUnit.MILLISECONDS));
        }

        assertEquals(
            List.of(
                "reading.new",
                "sensor.status",
                "alert.updated",
                "alert.raised"
            ),
            delegate.events
        );
    }

    @Test
    void criticalOnlyModeSkipsWarnings() throws Exception {

        BlockingQueue<String> sent = new LinkedBlockingQueue<>();

        try (TelegramAlertPublisher publisher =
                 new TelegramAlertPublisher(
                     new RecordingPublisher(),
                     sent::add,
                     TelegramConfig.Severity.CRITICAL
                 )) {

            publisher.publish("alert.raised", alert("WARNING", "HIGH_TEMP"));
            publisher.publish("alert.raised", alert("CRITICAL", "SENSOR_OFFLINE"));

            String text = sent.poll(5, TimeUnit.SECONDS);

            assertTrue(text != null && text.contains("SENSOR_OFFLINE"));
            assertNull(sent.poll(300, TimeUnit.MILLISECONDS));
        }
    }

    @Test
    void senderFailureDoesNotAffectDelegateOrCaller() throws Exception {

        RecordingPublisher delegate = new RecordingPublisher();
        CountDownLatch attempted = new CountDownLatch(2);

        try (TelegramAlertPublisher publisher =
                 new TelegramAlertPublisher(
                     delegate,
                     text -> {

                         attempted.countDown();

                         if (attempted.getCount() == 1) {
                             throw new IOException("network down");
                         }

                         throw new IllegalStateException("boom");
                     },
                     TelegramConfig.Severity.WARNING
                 )) {

            publisher.publish("alert.raised", alert("WARNING", "HIGH_TEMP"));
            publisher.publish("alert.raised", alert("CRITICAL", "LOW_TEMP"));

            assertTrue(attempted.await(5, TimeUnit.SECONDS));
        }

        assertEquals(2, delegate.events.size());
    }

    @Test
    void slowSenderNeverBlocksPublishAndOverflowIsDropped()
        throws Exception {

        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch firstStarted = new CountDownLatch(1);
        CopyOnWriteArrayList<String> sent = new CopyOnWriteArrayList<>();

        TelegramAlertPublisher publisher = new TelegramAlertPublisher(
            new RecordingPublisher(),
            text -> {

                firstStarted.countDown();

                try {

                    release.await(10, TimeUnit.SECONDS);

                } catch (InterruptedException e) {

                    Thread.currentThread().interrupt();
                }

                sent.add(text);
            },
            TelegramConfig.Severity.WARNING
        );

        try {

            long startedAt = System.nanoTime();

            // 1 đang gửi + hàng đợi đầy + dư: phải trả về ngay, không treo.
            for (int i = 0; i < TelegramAlertPublisher.QUEUE_CAPACITY + 50; i++) {

                publisher.publish(
                    "alert.raised",
                    alert("WARNING", "HIGH_TEMP")
                );

                if (i == 0) {
                    assertTrue(firstStarted.await(5, TimeUnit.SECONDS));
                }
            }

            assertTrue(
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
                    < 2000,
                "publish must not block on a slow Telegram"
            );

        } finally {

            release.countDown();
            publisher.close();
        }

        assertTrue(
            sent.size() <= TelegramAlertPublisher.QUEUE_CAPACITY + 1,
            "at most the queue plus the in-flight message are delivered"
        );
    }

    @Test
    void formatIncludesReasonAndIsTruncated() {

        Map<String, Object> anomaly = alert("WARNING", "DATA_ANOMALY");

        anomaly.put("reason", "SPIKE");

        String text = TelegramAlertPublisher.format(anomaly);

        assertTrue(text.contains("Lý do: SPIKE"));

        anomaly.put("message", "x".repeat(10_000));

        assertTrue(
            TelegramAlertPublisher.format(anomaly).length()
                <= TelegramAlertPublisher.MAX_TEXT_LENGTH
        );
    }
}
