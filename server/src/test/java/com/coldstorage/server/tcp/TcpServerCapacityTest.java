package com.coldstorage.server.tcp;

import com.coldstorage.server.alert.AlertService;
import com.coldstorage.server.realtime.NoOpRealtimePublisher;
import com.coldstorage.server.repository.SensorRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mỗi sensor chiếm một worker suốt phiên, nên số sensor đồng thời bị chặn bởi
 * maxConnections. Pool cố định 64 trước đây khiến 36/100 sensor không AUTH được.
 */
class TcpServerCapacityTest {

    private static final Clock CLOCK = Clock.fixed(
        Instant.parse("2026-12-27T08:00:00Z"),
        ZoneOffset.UTC
    );

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final List<Socket> clients = new ArrayList<>();

    private TcpServer server;
    private Thread serverThread;

    @AfterEach
    void tearDown() throws Exception {

        for (Socket client : clients) {

            try {

                client.close();

            } catch (IOException ignored) {
                // đóng best-effort
            }
        }

        if (server != null) {
            server.stop();
        }

        if (serverThread != null) {
            serverThread.join(5000);
        }
    }

    @Test
    void authenticatesOneHundredSensorsConcurrently() throws Exception {

        startServer(TcpServer.DEFAULT_MAX_CONNECTIONS);

        List<BufferedReader> readers = new ArrayList<>();

        for (int i = 1; i <= 100; i++) {

            Socket socket = connect();

            send(socket, authMessage(sensorId(i)));
            readers.add(reader(socket));
        }

        for (int i = 0; i < readers.size(); i++) {

            JsonNode reply = MAPPER.readTree(
                readers.get(i).readLine()
            );

            assertEquals(
                "AUTH_ACK",
                reply.path("type").asText(),
                "sensor " + sensorId(i + 1) + " must be authenticated"
            );
        }

        assertEquals(100, server.activeConnections());
    }

    @Test
    void rejectsConnectionsBeyondCapacityWithoutAffectingOthers()
        throws Exception {

        startServer(3);

        List<BufferedReader> accepted = new ArrayList<>();

        for (int i = 1; i <= 3; i++) {

            Socket socket = connect();

            send(socket, authMessage(sensorId(i)));

            BufferedReader reader = reader(socket);

            assertAuthAck(reader);
            accepted.add(reader);
        }

        // Kết nối thứ 4 bị đóng ngay, không phải chờ hết hạn AUTH (5 giây).
        Socket extra = connect();
        BufferedReader extraReader = reader(extra);

        long startedAt = System.nanoTime();

        assertNull(
            readLineOrNull(extraReader),
            "connection over capacity must be closed by the server"
        );

        assertTrue(
            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
                < 2000,
            "over-capacity connection must be rejected immediately"
        );

        // Ba phiên đầu vẫn hoạt động.
        for (int i = 0; i < accepted.size(); i++) {

            Socket socket = clients.get(i);

            send(socket, heartbeatMessage(i + 10));

            assertEquals(
                "ACK",
                MAPPER.readTree(accepted.get(i).readLine())
                    .path("type")
                    .asText()
            );
        }
    }

    @Test
    void acceptsNewConnectionAfterCapacityIsFreed() throws Exception {

        startServer(1);

        Socket first = connect();

        send(first, authMessage(sensorId(1)));
        assertAuthAck(reader(first));

        first.close();

        // Worker cần một chút thời gian để nhận ra socket đã đóng và trả về pool.
        boolean authenticated = false;

        for (int attempt = 0; attempt < 50 && !authenticated; attempt++) {

            Socket next = connect();

            send(next, authMessage(sensorId(2)));

            String line = readLineOrNull(reader(next));

            if (line != null
                && "AUTH_ACK".equals(
                    MAPPER.readTree(line).path("type").asText()
                )) {

                authenticated = true;

            } else {

                next.close();
                Thread.sleep(100);
            }
        }

        assertTrue(
            authenticated,
            "capacity must be reusable after a session ends"
        );
    }

    @Test
    void rejectsInvalidMaxConnections() {

        assertThrows(
            IllegalArgumentException.class,
            () -> new TcpServer(
                0,
                new AnySensorRepository(),
                (sensorId, message) -> { },
                CLOCK,
                AlertService.noop(),
                new NoOpRealtimePublisher(),
                0
            )
        );
    }

    // ----- helpers -----

    private void startServer(int maxConnections) throws Exception {

        server = new TcpServer(
            0,
            new AnySensorRepository(),
            (sensorId, message) -> { },
            CLOCK,
            AlertService.noop(),
            new NoOpRealtimePublisher(),
            maxConnections
        );

        serverThread = new Thread(
            () -> {

                try {

                    server.start();

                } catch (IOException e) {

                    throw new IllegalStateException(e);
                }
            },
            "tcp-server-under-test"
        );

        serverThread.setDaemon(true);
        serverThread.start();

        assertTrue(server.awaitStarted(5, TimeUnit.SECONDS));
    }

    private Socket connect() throws IOException {

        Socket socket = new Socket(
            InetAddress.getLoopbackAddress(),
            server.localPort()
        );

        socket.setSoTimeout(10000);

        clients.add(socket);

        return socket;
    }

    private static BufferedReader reader(Socket socket)
        throws IOException {

        return new BufferedReader(
            new InputStreamReader(
                socket.getInputStream(),
                StandardCharsets.UTF_8
            )
        );
    }

    private static void send(Socket socket, String line)
        throws IOException {

        socket.getOutputStream().write(
            line.getBytes(StandardCharsets.UTF_8)
        );

        socket.getOutputStream().flush();
    }

    /** Đọc một dòng; null nếu server đã đóng kết nối (kể cả bị reset). */
    private static String readLineOrNull(BufferedReader reader)
        throws IOException {

        try {

            return reader.readLine();

        } catch (SocketTimeoutException e) {

            throw new AssertionError(
                "server neither replied nor closed the connection",
                e
            );

        } catch (IOException e) {

            return null;
        }
    }

    private static void assertAuthAck(BufferedReader reader)
        throws IOException {

        String line = reader.readLine();

        assertNotNull(line);

        assertEquals(
            "AUTH_ACK",
            MAPPER.readTree(line).path("type").asText()
        );
    }

    private static String sensorId(int index) {

        return "S-%03d".formatted(index);
    }

    private static String authMessage(String sensorId) {

        return """
            {"v":1,"type":"AUTH","id":"1","ts":"%s","payload":{"sensorId":"%s","token":"token-%s"}}
            """.formatted(CLOCK.instant(), sensorId, sensorId);
    }

    private static String heartbeatMessage(int id) {

        return """
            {"v":1,"type":"HEARTBEAT","id":"%d","ts":"%s","payload":{}}
            """.formatted(id, CLOCK.instant());
    }

    /** Chấp nhận mọi sensor có token "token-" + sensorId; không cần database. */
    private static final class AnySensorRepository
        implements SensorRepository {

        @Override
        public boolean authenticate(String sensorId, String token) {

            return ("token-" + sensorId).equals(token);
        }

        @Override
        public StatusUpdate markOnline(String sensorId, Instant seenAt)
            throws SQLException {

            return new StatusUpdate(true, seenAt);
        }

        @Override
        public void updateLastSeen(String sensorId, Instant seenAt) {
        }

        @Override
        public StatusUpdate markOffline(String sensorId) {

            return new StatusUpdate(true, null);
        }
    }
}
