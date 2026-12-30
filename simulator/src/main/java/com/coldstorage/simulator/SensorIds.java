package com.coldstorage.simulator;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Quy ước đặt tên sensor và token demo (khớp deploy seed V2 và seed-load-test.sql). */
public final class SensorIds {

    private static final Pattern FULL = Pattern.compile("(?i)s-(\\d{1,3})(b?)");
    private static final Pattern DIGITS = Pattern.compile("(\\d{1,3})(?i:(b?))");

    private SensorIds() {
    }

    public static String format(int number) {
        return String.format("S-%03d", number);
    }

    public static String token(int number) {
        return String.format("demo-token-s%03d", number);
    }

    /** Sensor dự phòng của sensor số number: S-001B (seed bằng deploy/seed-backup-sensors.sql). */
    public static String formatBackup(int number) {
        return format(number) + "B";
    }

    public static String tokenBackup(int number) {
        return token(number) + "b";
    }

    /** Chấp nhận "S-001", "s-1" hoặc "1". Trả về dạng chuẩn "S-001", hoặc null nếu không hợp lệ. */
    public static String normalize(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        Matcher full = FULL.matcher(trimmed);
        if (full.matches()) {
            return format(Integer.parseInt(full.group(1))) + full.group(2).toUpperCase();
        }
        Matcher digits = DIGITS.matcher(trimmed);
        if (digits.matches()) {
            return format(Integer.parseInt(digits.group(1))) + digits.group(2).toUpperCase();
        }
        return null;
    }
}
