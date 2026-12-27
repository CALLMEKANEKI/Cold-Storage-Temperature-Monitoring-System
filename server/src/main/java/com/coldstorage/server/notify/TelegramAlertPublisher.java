package com.coldstorage.server.notify;

import com.coldstorage.server.realtime.RealtimePublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Bọc một RealtimePublisher: mọi sự kiện vẫn chuyển tiếp như cũ, riêng
 * {@code alert.raised} còn được gửi sang Telegram. Việc gửi chạy ở một luồng nền
 * riêng với hàng đợi giới hạn, nên Telegram chậm hoặc lỗi không làm chậm hay
 * làm hỏng luồng nhận số đo và sinh cảnh báo.
 */
public final class TelegramAlertPublisher
    implements RealtimePublisher, AutoCloseable {

    private static final Logger LOGGER =
        LoggerFactory.getLogger(TelegramAlertPublisher.class);

    static final int QUEUE_CAPACITY = 100;
    static final int MAX_TEXT_LENGTH = 4000;

    private final RealtimePublisher delegate;
    private final TelegramSender sender;
    private final TelegramConfig.Severity minSeverity;
    private final ThreadPoolExecutor executor;

    public TelegramAlertPublisher(
        RealtimePublisher delegate,
        TelegramSender sender,
        TelegramConfig.Severity minSeverity
    ) {

        this.delegate = delegate;
        this.sender = sender;
        this.minSeverity = minSeverity;

        this.executor = new ThreadPoolExecutor(
            1,
            1,
            0,
            TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(QUEUE_CAPACITY),
            runnable -> {

                Thread thread = new Thread(
                    runnable,
                    "telegram-sender"
                );

                thread.setDaemon(true);

                return thread;
            }
        );
    }

    @Override
    public void publish(String event, Object data) {

        delegate.publish(event, data);

        if (!"alert.raised".equals(event)
            || !(data instanceof Map<?, ?> alert)) {

            return;
        }

        if (!minSeverity.accepts(text(alert.get("severity")))) {
            return;
        }

        String message = format(alert);

        try {

            executor.execute(() -> deliver(alert.get("id"), message));

        } catch (RejectedExecutionException e) {

            LOGGER.warn(
                "Telegram queue is full; dropping notification for alert {}",
                alert.get("id")
            );
        }
    }

    private void deliver(Object alertId, String message) {

        try {

            sender.send(message);

            LOGGER.info(
                "Telegram notification sent for alert {}",
                alertId
            );

        } catch (IOException | RuntimeException e) {

            LOGGER.warn(
                "Telegram notification failed for alert {}: {}",
                alertId,
                e.getMessage()
            );
        }
    }

    static String format(Map<?, ?> alert) {

        String severity = text(alert.get("severity"));
        String icon = "CRITICAL".equals(severity) ? "🔴" : "🟠";

        StringBuilder out = new StringBuilder();

        out.append(icon)
            .append(' ')
            .append(severity)
            .append(" | ")
            .append(text(alert.get("type")))
            .append('\n');

        out.append("Sensor: ")
            .append(text(alert.get("sensorId")))
            .append('\n');

        String message = text(alert.get("message"));

        if (!message.isEmpty()) {
            out.append(message).append('\n');
        }

        String reason = text(alert.get("reason"));

        if (!reason.isEmpty()) {
            out.append("Lý do: ").append(reason).append('\n');
        }

        out.append("Lúc: ")
            .append(text(alert.get("raisedAt")))
            .append(" (UTC)\n");

        out.append("Cảnh báo #").append(text(alert.get("id")));

        String result = out.toString();

        return result.length() > MAX_TEXT_LENGTH
            ? result.substring(0, MAX_TEXT_LENGTH)
            : result;
    }

    private static String text(Object value) {

        return value == null ? "" : value.toString();
    }

    @Override
    public void close() {

        executor.shutdown();

        try {

            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }

        } catch (InterruptedException e) {

            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
