package com.coldstorage.server.notify;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpTelegramSenderTest {

    private static final String TOKEN = "123456:SECRET-TOKEN";

    private HttpServer server;
    private final AtomicReference<String> path = new AtomicReference<>();
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(200);

    @BeforeEach
    void start() throws IOException {

        server = HttpServer.create(
            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0),
            0
        );

        server.createContext("/", exchange -> {

            path.set(exchange.getRequestURI().getPath());

            body.set(
                new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8
                )
            );

            exchange.sendResponseHeaders(status.get(), -1);
            exchange.close();
        });

        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private HttpTelegramSender sender() {

        return new HttpTelegramSender(
            TelegramConfig.fromEnvironment(
                Map.of(
                    "TELEGRAM_BOT_TOKEN", TOKEN,
                    "TELEGRAM_CHAT_ID", "-100200",
                    "TELEGRAM_API_BASE",
                    "http://127.0.0.1:" + server.getAddress().getPort()
                )
            )
        );
    }

    @Test
    void postsFormEncodedMessageToSendMessageEndpoint() throws Exception {

        sender().send("🔴 CRITICAL | SENSOR_OFFLINE\nSensor: S-002 & more");

        assertEquals("/bot" + TOKEN + "/sendMessage", path.get());

        String decoded = URLDecoder.decode(
            body.get(),
            StandardCharsets.UTF_8
        );

        assertTrue(decoded.contains("chat_id=-100200"));
        assertTrue(decoded.contains("text=🔴 CRITICAL | SENSOR_OFFLINE\nSensor: S-002 & more"));
    }

    @Test
    void non2xxResponseFailsWithoutLeakingTheToken() {

        status.set(401);

        IOException e = assertThrows(
            IOException.class,
            () -> sender().send("hello")
        );

        assertTrue(e.getMessage().contains("401"));
        assertFalse(e.getMessage().contains("SECRET-TOKEN"));
    }

    @Test
    void connectionFailureDoesNotLeakTheToken() {

        server.stop(0);

        IOException e = assertThrows(
            IOException.class,
            () -> sender().send("hello")
        );

        assertFalse(
            String.valueOf(e.getMessage()).contains("SECRET-TOKEN")
        );
    }
}
