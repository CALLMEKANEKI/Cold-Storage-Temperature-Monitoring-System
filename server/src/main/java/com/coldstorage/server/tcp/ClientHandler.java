package com.coldstorage.server.tcp;

import com.coldstorage.server.repository.SensorAuthenticator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.concurrent.TimeUnit;

public final class ClientHandler implements Runnable {

    private static final Logger LOGGER =
        LoggerFactory.getLogger(ClientHandler.class);

    private static final ObjectMapper MAPPER =
        new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private static final int MAX_LINE_BYTES = 4096;
    private static final int AUTH_TIMEOUT_MS = 5000;
    private static final int HEARTBEAT_INTERVAL_MS = 10000;
    private static final int SESSION_TIMEOUT_MS = 30000;
    private static final int MAX_CONSECUTIVE_ERRORS = 10;

    private static final Set<String> MESSAGE_TYPES = Set.of(
        "AUTH", "AUTH_ACK", "SENSOR_DATA",
        "HEARTBEAT", "ACK", "ERROR"
    );

    private final Socket clientSocket;
    private final SensorAuthenticator sensorRepository;

    private final long connectionStartedAt = System.nanoTime();

    public ClientHandler(
        Socket clientSocket,
        SensorAuthenticator sensorRepository
    ) {
        this.clientSocket = clientSocket;
        this.sensorRepository = sensorRepository;
    }

     enum AuthResult {
        SUCCESS,
        RETRY,
        CLOSE
    }

    @Override
    public void run() {

        try (
            Socket socket = clientSocket;
            InputStream input = new BufferedInputStream(
                socket.getInputStream());
            OutputStream output = socket.getOutputStream()
        ) {

            LOGGER.info("Client connected: {}",
                socket.getRemoteSocketAddress());

            ByteArrayOutputStream buffer =
                new ByteArrayOutputStream();

            boolean authenticated = false;
            int consecutiveErrors = 0;

            while (true) {

                if (!authenticated) {

                    long elapsed = System.nanoTime()
                        - connectionStartedAt;

                    long remaining = TimeUnit.MILLISECONDS
                        .toNanos(AUTH_TIMEOUT_MS) - elapsed;

                    if (remaining <= 0) {
                        sendError(output, null, "TIMEOUT",
                            "AUTH timeout", true);
                        return;
                    }

                    socket.setSoTimeout((int) Math.max(1,
                        TimeUnit.NANOSECONDS.toMillis(remaining)));
                }

                int value;

                try {
                    value = input.read();
                } catch (SocketTimeoutException e) {
                    sendError(output, null, "TIMEOUT",
                        "Connection timeout", true);
                    return;
                }

                if (value == -1) {
                    break;
                }

                if (value == '\n') {

                    LOGGER.debug("Received message: {} bytes",
                        buffer.size());

                    if (!authenticated) {

                        AuthResult result = handleAuth(
                            buffer.toByteArray(), output
                        );

                        if (result == AuthResult.CLOSE) {
                            return;
                        }

                        if (result == AuthResult.SUCCESS) {

                            authenticated = true;
                            consecutiveErrors = 0;

                            socket.setSoTimeout(
                                SESSION_TIMEOUT_MS
                            );

                        } else {

                            consecutiveErrors++;

                            if (consecutiveErrors
                                >= MAX_CONSECUTIVE_ERRORS) {

                                sendError(output, null,
                                    "TOO_MANY_ERRORS",
                                    "Too many consecutive errors",
                                    true);

                                return;
                            }
                        }

                    } else {

                        // SENSOR_DATA and HEARTBEAT
                        // will be implemented in subsequent tasks.

                        LOGGER.debug("Authenticated message received");
                    }

                    buffer.reset();

                } else {

                    if (buffer.size() >= MAX_LINE_BYTES) {

                        sendError(output, null,
                            "INVALID_MESSAGE",
                            "Message exceeds 4096 bytes",
                            true);

                        LOGGER.warn("Message exceeds maximum line size");

                        return;
                    }

                    buffer.write(value);
                }
            }

        } catch (IOException e) {

            LOGGER.warn("Client connection error", e);

        } finally {

            LOGGER.info("Client disconnected: {}",
                clientSocket.getRemoteSocketAddress());
        }
    }

     AuthResult handleAuth(
        byte[] data,
        OutputStream output
    ) throws IOException {

        JsonNode message;

        try {

            String json = StandardCharsets.UTF_8
                .newDecoder()
                .decode(ByteBuffer.wrap(data))
                .toString();

            message = MAPPER.readTree(json);

        } catch (JsonProcessingException |
                 CharacterCodingException e) {

            sendError(output, null, "INVALID_JSON",
                "Invalid JSON", false);

            return AuthResult.RETRY;
        }

        if (message == null || message.isMissingNode()) {

            sendError(output, null, "INVALID_JSON",
                "Empty JSON message", false);

            return AuthResult.RETRY;
        }

        String refId = message.path("id").isTextual()
            ? message.path("id").asText()
            : null;

        if (!message.isObject()
            || !message.path("v").isIntegralNumber()
            || !message.path("v").canConvertToInt()
            || !message.path("type").isTextual()
            || refId == null
            || !message.path("ts").isTextual()
            || !message.path("payload").isObject()) {

            sendError(output, refId, "INVALID_MESSAGE",
                "Invalid message envelope", false);

            return AuthResult.RETRY;
        }

        String timestamp = message.path("ts").asText();

        try {

            if (!timestamp.endsWith("Z")) {
                throw new DateTimeParseException(
                    "UTC timestamp required", timestamp, 0);
            }

            Instant.parse(timestamp);

        } catch (DateTimeParseException e) {

            sendError(output, refId, "INVALID_MESSAGE",
                "Invalid timestamp format", false);

            return AuthResult.RETRY;
        }

        if (message.path("v").asInt() != 1) {

            sendError(output, refId, "UNSUPPORTED_VERSION",
                "Unsupported protocol version", true);

            return AuthResult.CLOSE;
        }

        String type = message.path("type").asText();

        if (!MESSAGE_TYPES.contains(type)) {

            sendError(output, refId, "UNKNOWN_TYPE",
                "Unknown message type", false);

            return AuthResult.RETRY;
        }

        if (!"AUTH".equals(type)) {

            sendError(output, refId, "UNAUTHENTICATED",
                "AUTH is required", true);

            return AuthResult.CLOSE;
        }

        JsonNode payload = message.path("payload");

        if (!payload.path("sensorId").isTextual()
            || !payload.path("token").isTextual()
            || payload.path("sensorId").asText().length() > 32
            || (payload.has("client")
            && !payload.path("client").isTextual())) {

            sendError(output, refId, "INVALID_MESSAGE",
                "Invalid AUTH payload", false);

            return AuthResult.RETRY;
        }

        String sensorId = payload.path("sensorId").asText();
        String token = payload.path("token").asText();

        try {

            if (!sensorRepository.authenticate(sensorId, token)) {

                sendError(output, refId, "AUTH_FAILED",
                    "Authentication failed", true);

                LOGGER.warn("Sensor authentication failed");

                return AuthResult.CLOSE;
            }

        } catch (SQLException e) {

            LOGGER.error("Database authentication error", e);

            sendError(output, refId, "INTERNAL_ERROR",
                "Database error", false);

            return AuthResult.RETRY;
        }

        sendAuthAck(output, refId);

        LOGGER.info("Sensor authenticated: {}", sensorId);

        return AuthResult.SUCCESS;
    }

    private void sendAuthAck(
        OutputStream output,
        String refId
    ) throws IOException {

        ObjectNode response = MAPPER.createObjectNode();

        response.put("v", 1);
        response.put("type", "AUTH_ACK");
        response.put("ts", Instant.now().toString());

        ObjectNode payload = response.putObject("payload");

        payload.put("refId", refId);
        payload.put("status", "OK");
        payload.put("heartbeatIntervalMs", HEARTBEAT_INTERVAL_MS);
        payload.put("sessionTimeoutMs", SESSION_TIMEOUT_MS);

        sendResponse(output, response);
    }

    private void sendError(
        OutputStream output,
        String refId,
        String code,
        String message,
        boolean fatal
    ) throws IOException {

        ObjectNode response = MAPPER.createObjectNode();

        response.put("v", 1);
        response.put("type", "ERROR");
        response.put("ts", Instant.now().toString());

        ObjectNode payload = response.putObject("payload");

        if (refId != null) {
            payload.put("refId", refId);
        }

        payload.put("code", code);
        payload.put("message", message);
        payload.put("fatal", fatal);

        sendResponse(output, response);
    }

    private void sendResponse(
        OutputStream output,
        ObjectNode response
    ) throws IOException {

        output.write(MAPPER.writeValueAsBytes(response));
        output.write('\n');
        output.flush();
    }
}
