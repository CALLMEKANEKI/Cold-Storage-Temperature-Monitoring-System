package com.coldstorage.server;

/**
 * Điểm vào của server. Đây chỉ là khung khởi tạo để Maven build được.
 * BE: thay phần này bằng TCP server (cổng TCP_PORT) theo docs/PROTOCOL.md.
 * Lead: gắn REST/WebSocket (Javalin, cổng HTTP_PORT) theo docs/API.md.
 * Khi có logger thật (slf4j), bỏ System.out.
 */
public final class ServerApplication {

    private ServerApplication() {
    }

    public static void main(String[] args) {
        System.out.println("Cold Storage server: project skeleton, no features yet.");
    }
}
