package com.coldstorage.server.tcp;

import com.coldstorage.server.repository.SensorAuthenticator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientHandlerTest {

    private static final ObjectMapper MAPPER =
        new ObjectMapper();

    private static final Clock CLOCK = Clock.fixed(
        Instant.parse("2026-12-20T08:00:00Z"),
        ZoneOffset.UTC
    );

    private static final SensorAuthenticator AUTHENTICATOR =
        (sensorId, token) ->
            "S-001".equals(sensorId)
                && "test-token".equals(token);

    @Test
    void acceptsValidAuth() throws IOException {

        TestResponse response = process(
            createMessage(1, "AUTH", "S-001", "test-token")
        );

        assertEquals(ClientHandler.MessageResult.SUCCESS,
            response.result());

        assertEquals("AUTH_ACK",
            response.json().path("type").asText());

        JsonNode payload = response.json().path("payload");

        assertEquals("1", payload.path("refId").asText());
        assertEquals("OK", payload.path("status").asText());

        assertEquals(10000,
            payload.path("heartbeatIntervalMs").asInt());

        assertEquals(30000,
            payload.path("sessionTimeoutMs").asInt());
    }

    @Test
    void rejectsInvalidToken() throws IOException {

        TestResponse response = process(
            createMessage(1, "AUTH", "S-001", "wrong-token")
        );

        assertError(response, "AUTH_FAILED", true);
    }

    @Test
    void rejectsUnknownSensor() throws IOException {

        TestResponse response = process(
            createMessage(1, "AUTH", "S-999", "test-token")
        );

        assertError(response, "AUTH_FAILED", true);
    }

    @Test
    void rejectsMessageBeforeAuthentication()
        throws IOException {

        TestResponse response = process(
            createMessage(1, "SENSOR_DATA", "S-001", "test-token")
        );

        assertError(response, "UNAUTHENTICATED", true);
    }

    @Test
    void rejectsInvalidJson() throws IOException {

        TestResponse response = process("hello");

        assertError(response, "INVALID_JSON", false);
    }

    @Test
    void rejectsUnsupportedVersion() throws IOException {

        TestResponse response = process(
            createMessage(2, "AUTH", "S-001", "test-token")
        );

        assertError(response, "UNSUPPORTED_VERSION", true);
    }

    @Test
    void rejectsUnknownMessageType() throws IOException {

        TestResponse response = process(
            createMessage(1, "FOO", "S-001", "test-token")
        );

        assertError(response, "UNKNOWN_TYPE", false);
    }

    private TestResponse process(String message)
        throws IOException {

        try (
            Socket socket = new Socket();
            ByteArrayOutputStream output =
                new ByteArrayOutputStream()
        ) {

            ClientHandler handler =
                new ClientHandler(
                    socket,
                    AUTHENTICATOR,
                    (sensorId, validatedMessage) -> {
                    },
                    CLOCK
                );

            ClientHandler.MessageResult result =
                handler.handleMessage(
                    message.getBytes(StandardCharsets.UTF_8),
                    output
                );

            JsonNode json = MAPPER.readTree(
                output.toByteArray()
            );

            return new TestResponse(result, json);
        }
    }

    private String createMessage(
        int version,
        String type,
        String sensorId,
        String token
    ) {

        ObjectNode message = MAPPER.createObjectNode();

        message.put("v", version);
        message.put("type", type);
        message.put("id", "1");
        message.put("ts", CLOCK.instant().toString());

        ObjectNode payload = message.putObject("payload");

        if ("SENSOR_DATA".equals(type)) {
            payload.put("temperature", -18.4);
        } else {
            payload.put("sensorId", sensorId);
            payload.put("token", token);
        }

        return message.toString();
    }

    private void assertError(
        TestResponse response,
        String expectedCode,
        boolean expectedFatal
    ) {

        assertEquals("ERROR",
            response.json().path("type").asText());

        JsonNode payload = response.json().path("payload");

        assertEquals(expectedCode,
            payload.path("code").asText());

        if (expectedFatal) {

            assertTrue(payload.path("fatal").asBoolean());

            assertEquals(ClientHandler.MessageResult.CLOSE,
                response.result());

        } else {

            assertFalse(payload.path("fatal").asBoolean());

            assertEquals(ClientHandler.MessageResult.RETRY,
                response.result());
        }
    }

    private record TestResponse(
        ClientHandler.MessageResult result,
        JsonNode json
    ) {
    }
}
