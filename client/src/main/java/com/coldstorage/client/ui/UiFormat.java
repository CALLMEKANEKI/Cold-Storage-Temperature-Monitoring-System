package com.coldstorage.client.ui;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class UiFormat {
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(ZoneId.systemDefault());
    static final DateTimeFormatter TIME_SHORT = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    static final DateTimeFormatter TIME_HM = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    private UiFormat() {}

    static String time(Instant instant) {
        return instant == null ? "--" : TIME.format(instant);
    }

    static String temp(double value) {
        return "%.1f °C".formatted(value);
    }

    static String hum(double value) {
        return "%.1f %%".formatted(value);
    }

    static String oneDecimal(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
