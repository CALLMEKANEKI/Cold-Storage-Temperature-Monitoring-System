package com.coldstorage.server.notify;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelegramConfigTest {

    @Test
    void isDisabledWithoutTokenAndChatId() {

        assertFalse(TelegramConfig.fromEnvironment(Map.of()).enabled());

        assertFalse(
            TelegramConfig.fromEnvironment(
                Map.of("TELEGRAM_BOT_TOKEN", "abc")
            ).enabled()
        );

        assertFalse(
            TelegramConfig.fromEnvironment(
                Map.of("TELEGRAM_CHAT_ID", "123")
            ).enabled()
        );

        assertFalse(
            TelegramConfig.fromEnvironment(
                Map.of(
                    "TELEGRAM_BOT_TOKEN", "  ",
                    "TELEGRAM_CHAT_ID", "123"
                )
            ).enabled()
        );
    }

    @Test
    void isEnabledWithBothValuesAndUsesDefaults() {

        TelegramConfig config = TelegramConfig.fromEnvironment(
            Map.of(
                "TELEGRAM_BOT_TOKEN", " 123:secret ",
                "TELEGRAM_CHAT_ID", " -100200 "
            )
        );

        assertTrue(config.enabled());
        assertEquals("123:secret", config.botToken());
        assertEquals("-100200", config.chatId());
        assertEquals("https://api.telegram.org", config.apiBase());
        assertEquals(
            TelegramConfig.Severity.WARNING,
            config.minSeverity()
        );
    }

    @Test
    void parsesSeverityAndApiBase() {

        TelegramConfig config = TelegramConfig.fromEnvironment(
            Map.of(
                "TELEGRAM_BOT_TOKEN", "t",
                "TELEGRAM_CHAT_ID", "c",
                "TELEGRAM_MIN_SEVERITY", "critical",
                "TELEGRAM_API_BASE", "http://localhost:9999/"
            )
        );

        assertEquals(
            TelegramConfig.Severity.CRITICAL,
            config.minSeverity()
        );

        assertEquals("http://localhost:9999", config.apiBase());
    }

    @Test
    void rejectsInvalidSeverityAndApiBase() {

        assertThrows(
            IllegalArgumentException.class,
            () -> TelegramConfig.fromEnvironment(
                Map.of("TELEGRAM_MIN_SEVERITY", "INFO")
            )
        );

        assertThrows(
            IllegalArgumentException.class,
            () -> TelegramConfig.fromEnvironment(
                Map.of("TELEGRAM_API_BASE", "ftp://example.com")
            )
        );
    }

    @Test
    void toStringNeverContainsTheToken() {

        TelegramConfig config = TelegramConfig.fromEnvironment(
            Map.of(
                "TELEGRAM_BOT_TOKEN", "123:very-secret",
                "TELEGRAM_CHAT_ID", "42"
            )
        );

        assertFalse(config.toString().contains("very-secret"));
    }
}
