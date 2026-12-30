package com.coldstorage.simulator;

import java.util.ArrayList;
import java.util.List;

/** Một địa chỉ TCP của server. */
public record Endpoint(String host, int port) {

    public Endpoint {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("host must not be blank");
        }
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("port must be between 1 and 65535, got " + port);
        }
    }

    /**
     * Phân tích danh sách "host[:port],host[:port]". Mục không ghi cổng dùng defaultPort.
     * Thứ tự là thứ tự ưu tiên: server đầu tiên được thử trước.
     */
    public static List<Endpoint> parseList(String text, int defaultPort) {
        List<Endpoint> result = new ArrayList<>();
        for (String part : text.split(",")) {
            String entry = part.trim();
            if (entry.isEmpty()) {
                continue;
            }
            int colon = entry.lastIndexOf(':');
            if (colon < 0) {
                result.add(new Endpoint(entry, defaultPort));
                continue;
            }
            String portText = entry.substring(colon + 1);
            try {
                result.add(new Endpoint(entry.substring(0, colon), Integer.parseInt(portText)));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("invalid port in --host entry \"" + entry + "\"");
            }
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("--host must not be blank");
        }
        return List.copyOf(result);
    }

    @Override
    public String toString() {
        return host + ":" + port;
    }
}
