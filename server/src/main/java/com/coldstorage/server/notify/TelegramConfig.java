package com.coldstorage.server.notify;

import java.net.URI;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Cấu hình cảnh báo Telegram, đọc từ biến môi trường. Tính năng chỉ bật khi có
 * cả TELEGRAM_BOT_TOKEN và TELEGRAM_CHAT_ID.
 */
public record TelegramConfig(
    String botToken,
    String chatId,
    String apiBase,
    Severity minSeverity
) {

    public enum Severity {
        WARNING,
        CRITICAL;

        boolean accepts(String value) {

            if (this == WARNING) {
                return true;
            }

            return "CRITICAL".equalsIgnoreCase(value);
        }
    }

    static final String DEFAULT_API_BASE = "https://api.telegram.org";

    private static final Pattern TOKEN_FORMAT =
        Pattern.compile("[A-Za-z0-9:_-]*");

    public TelegramConfig {

        // Token được ghép vào URL. Kiểm tra trước ở đây vì lỗi của URI.create
        // chứa nguyên chuỗi URL, tức là làm lộ token ra log.
        if (botToken != null
            && !TOKEN_FORMAT.matcher(botToken).matches()) {

            throw new IllegalArgumentException(
                "TELEGRAM_BOT_TOKEN contains invalid characters"
            );
        }
    }

    public boolean enabled() {

        return botToken != null
            && !botToken.isBlank()
            && chatId != null
            && !chatId.isBlank();
    }

    public static TelegramConfig disabled() {

        return new TelegramConfig(
            "",
            "",
            DEFAULT_API_BASE,
            Severity.WARNING
        );
    }

    public static TelegramConfig fromEnvironment(
        Map<String, String> env
    ) {

        String token = trim(env.get("TELEGRAM_BOT_TOKEN"));
        String chatId = trim(env.get("TELEGRAM_CHAT_ID"));

        String apiBase = trim(env.get("TELEGRAM_API_BASE"));

        if (apiBase.isEmpty()) {
            apiBase = DEFAULT_API_BASE;
        }

        // Token được ghép vào URL: chỉ cho phép http(s) để tránh cấu hình nhầm.
        URI uri = URI.create(apiBase);

        if (uri.getScheme() == null
            || !(uri.getScheme().equals("https")
            || uri.getScheme().equals("http"))) {

            throw new IllegalArgumentException(
                "TELEGRAM_API_BASE must start with http:// or https://"
            );
        }

        String severityName = trim(env.get("TELEGRAM_MIN_SEVERITY"));

        Severity severity = Severity.WARNING;

        if (!severityName.isEmpty()) {

            try {

                severity = Severity.valueOf(
                    severityName.toUpperCase()
                );

            } catch (IllegalArgumentException e) {

                throw new IllegalArgumentException(
                    "TELEGRAM_MIN_SEVERITY must be WARNING or CRITICAL"
                );
            }
        }

        return new TelegramConfig(
            token,
            chatId,
            stripTrailingSlash(apiBase),
            severity
        );
    }

    // Không in token trong log hoặc thông báo lỗi.
    @Override
    public String toString() {

        return "TelegramConfig[enabled=" + enabled()
            + ", apiBase=" + apiBase
            + ", minSeverity=" + minSeverity + "]";
    }

    private static String trim(String value) {

        return value == null ? "" : value.trim();
    }

    private static String stripTrailingSlash(String value) {

        return value.endsWith("/")
            ? value.substring(0, value.length() - 1)
            : value;
    }
}
