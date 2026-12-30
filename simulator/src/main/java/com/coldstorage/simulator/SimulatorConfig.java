package com.coldstorage.simulator;

import java.util.List;
import java.util.Map;

/**
 * Cấu hình dòng lệnh của simulator. Tùy chọn dòng lệnh ưu tiên hơn biến môi trường.
 */
public record SimulatorConfig(String host, int port, int sensors, int start, long intervalMs, boolean backup) {

    public static final String USAGE = """
            Usage: java -jar simulator.jar [options]
              --host <address>     Server address (default localhost, or env SERVER_HOST).
                       Backup servers: a comma-separated list "hostA,hostB:9001"; the first is preferred
              --port <port>        Server TCP port (default 9000, or env SERVER_PORT)
              --sensors <n>        Number of simulated sensors (default 5)
              --start <number>     Number of the first sensor (default 1; 6 starts at S-006)
              --interval-ms <ms>   Interval between readings, minimum 100 (default 2000)
              --backup             Also run a backup sensor S-00nB for each sensor (seed: deploy/seed-backup-sensors.sql)
              --help               Show this help
            """;

    /** Cấu hình không có sensor dự phòng. */
    public SimulatorConfig(String host, int port, int sensors, int start, long intervalMs) {
        this(host, port, sensors, start, intervalMs, false);
    }

    static final int MAX_SENSOR_NUMBER = 999;
    static final long MIN_INTERVAL_MS = 100;

    public SimulatorConfig {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("--host must not be blank");
        }
        Endpoint.parseList(host, 9000); // kiểm tra từng địa chỉ trong danh sách
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("--port must be between 1 and 65535, got " + port);
        }
        if (sensors < 1) {
            throw new IllegalArgumentException("--sensors must be at least 1, got " + sensors);
        }
        if (start < 1) {
            throw new IllegalArgumentException("--start must be at least 1, got " + start);
        }
        if (start + sensors - 1 > MAX_SENSOR_NUMBER) {
            throw new IllegalArgumentException("The last sensor would exceed S-" + MAX_SENSOR_NUMBER
                    + " (start=" + start + ", sensors=" + sensors + ")");
        }
        if (intervalMs < MIN_INTERVAL_MS) {
            throw new IllegalArgumentException("--interval-ms must be at least " + MIN_INTERVAL_MS
                    + " (limit of 10 messages per second per sensor in PROTOCOL.md), got " + intervalMs);
        }
    }

    /** Danh sách server theo thứ tự ưu tiên. --host có thể là "a,b:9001" để có server dự phòng. */
    public List<Endpoint> endpoints() {
        return Endpoint.parseList(host, port);
    }

    public static SimulatorConfig parse(String[] args, Map<String, String> env) {
        String host = env.getOrDefault("SERVER_HOST", "localhost");
        int port = number("SERVER_PORT", env.getOrDefault("SERVER_PORT", "9000"));
        int sensors = 5;
        int start = 1;
        long intervalMs = 2000;
        boolean backup = false;

        for (int i = 0; i < args.length; i++) {
            String option = args[i];
            switch (option) {
                case "--host" -> host = value(args, ++i, option);
                case "--port" -> port = number(option, value(args, ++i, option));
                case "--sensors" -> sensors = number(option, value(args, ++i, option));
                case "--start" -> start = number(option, value(args, ++i, option));
                case "--interval-ms" -> intervalMs = number(option, value(args, ++i, option));
                case "--backup" -> backup = true;
                default -> throw new IllegalArgumentException("Unknown option: " + option);
            }
        }
        return new SimulatorConfig(host, port, sensors, start, intervalMs, backup);
    }

    private static String value(String[] args, int index, String option) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Option " + option + " is missing a value");
        }
        return args[index];
    }

    private static int number(String name, String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " must be an integer, got \"" + text + "\"");
        }
    }
}
