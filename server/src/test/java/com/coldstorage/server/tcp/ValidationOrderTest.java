package com.coldstorage.server.tcp;

import com.coldstorage.server.protocol.MessageType;
import com.coldstorage.server.protocol.ProtocolMessage;
import com.coldstorage.server.repository.SensorAuthenticator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayOutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ValidationOrderTest {

    private static final ObjectMapper MAPPER =
        new ObjectMapper();

    private static final Clock CLOCK = Clock.fixed(
        Instant.parse("2026-12-23T08:00:00Z"),
        ZoneOffset.UTC
    );

    private static final Instant NOW =
        CLOCK.instant();

    private static final SensorAuthenticator AUTHENTICATOR =
        (sensorId, token) ->
            "S-001".equals(sensorId)
                && "test-token".equals(token);

    private static Stream<Arguments> validationCases() {

        return Stream.of(

            // P1: Version before type and timestamp format
            Arguments.of(
                "P1 - Unsupported version has priority",
                false,
                message(
                    2,
                    "FOO",
                    "2",
                    "invalid-time",
                    "{}"
                ),
                "UNSUPPORTED_VERSION",
                true
            ),

            // P2: Unknown message type
            Arguments.of(
                "P2 - Unknown message type",
                false,
                message(
                    1,
                    "FOO",
                    "2",
                    NOW.toString(),
                    "{}"
                ),
                "UNKNOWN_TYPE",
                false
            ),

            // P3: Authentication before payload and timestamp
            Arguments.of(
                "P3 - Authentication has priority",
                false,
                message(
                    1,
                    "SENSOR_DATA",
                    "2",
                    "invalid-time",
                    """
                    {"temperature":"abc"}
                    """
                ),
                "UNAUTHENTICATED",
                true
            ),

            // P4: Payload type before timestamp window
            Arguments.of(
                "P4 - Invalid payload before timestamp window",
                true,
                message(
                    1,
                    "SENSOR_DATA",
                    "2",
                    NOW.minusSeconds(7200).toString(),
                    """
                    {"temperature":"abc"}
                    """
                ),
                "INVALID_MESSAGE",
                false
            ),

            // P5: Payload range before timestamp window
            Arguments.of(
                "P5 - Out-of-range payload has priority",
                true,
                message(
                    1,
                    "SENSOR_DATA",
                    "2",
                    NOW.minusSeconds(7200).toString(),
                    """
                    {"temperature":75}
                    """
                ),
                "VALUE_OUT_OF_RANGE",
                false
            ),

            // P6: Invalid timestamp format
            Arguments.of(
                "P6 - Invalid timestamp format",
                true,
                message(
                    1,
                    "SENSOR_DATA",
                    "2",
                    "invalid-time",
                    """
                    {"temperature":-18.4}
                    """
                ),
                "INVALID_MESSAGE",
                false
            ),

            // P7: Envelope before protocol version
            Arguments.of(
                "P7 - Missing id before version validation",
                false,
                message(
                    2,
                    "AUTH",
                    null,
                    NOW.toString(),
                    """
                    {"sensorId":"S-001","token":"test-token"}
                    """
                ),
                "INVALID_MESSAGE",
                false
            ),

            // P8a: Exact lower boundary
            Arguments.of(
                "P8a - Accept exactly now minus one hour",
                true,
                message(
                    1,
                    "SENSOR_DATA",
                    "2",
                    NOW.minusSeconds(3600).toString(),
                    """
                    {"temperature":-18.4}
                    """
                ),
                null,
                false
            ),

            // P8b: Exact upper boundary
            Arguments.of(
                "P8b - Accept exactly now plus five minutes",
                true,
                message(
                    1,
                    "SENSOR_DATA",
                    "2",
                    NOW.plusSeconds(300).toString(),
                    """
                    {"temperature":-18.4}
                    """
                ),
                null,
                false
            ),

            // P8c: One second before the lower boundary
            Arguments.of(
                "P8c - Reject one second before lower boundary",
                true,
                message(
                    1,
                    "SENSOR_DATA",
                    "2",
                    NOW.minusSeconds(3601).toString(),
                    """
                    {"temperature":-18.4}
                    """
                ),
                "INVALID_TIMESTAMP",
                false
            ),

            // P8d: One second after the upper boundary
            Arguments.of(
                "P8d - Reject one second after upper boundary",
                true,
                message(
                    1,
                    "SENSOR_DATA",
                    "2",
                    NOW.plusSeconds(301).toString(),
                    """
                    {"temperature":-18.4}
                    """
                ),
                "INVALID_TIMESTAMP",
                false
            )
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("validationCases")
    void validatesMessagesInCorrectOrder(
        String testName,
        boolean authenticated,
        String json,
        String expectedCode,
        boolean expectedFatal
    ) throws Exception {

        AtomicReference<String> forwardedSensorId =
            new AtomicReference<>();

        AtomicReference<ProtocolMessage> forwardedMessage =
            new AtomicReference<>();

        try (
            Socket socket = new Socket();
            ByteArrayOutputStream output =
                new ByteArrayOutputStream()
        ) {

            ClientHandler handler = new ClientHandler(
                socket,
                AUTHENTICATOR,
                (sensorId, validatedMessage) -> {

                    forwardedSensorId.set(sensorId);

                    forwardedMessage.set(validatedMessage);
                },
                CLOCK
            );

            if (authenticated) {

                String authMessage = message(
                    1,
                    "AUTH",
                    "1",
                    NOW.toString(),
                    """
                    {"sensorId":"S-001","token":"test-token"}
                    """
                );

                ClientHandler.MessageResult authResult =
                    handler.handleMessage(
                        authMessage.getBytes(
                            StandardCharsets.UTF_8
                        ),
                        output
                    );

                assertEquals(
                    ClientHandler.MessageResult.SUCCESS,
                    authResult
                );

                JsonNode authResponse =
                    MAPPER.readTree(output.toByteArray());

                assertEquals(
                    "AUTH_ACK",
                    authResponse.path("type").asText()
                );

                assertEquals(
                    NOW.toString(),
                    authResponse.path("ts").asText()
                );

                assertEquals(
                    "OK",
                    authResponse.path("payload")
                        .path("status").asText()
                );

                output.reset();
            }

            ClientHandler.MessageResult result =
                handler.handleMessage(
                    json.getBytes(StandardCharsets.UTF_8),
                    output
                );

            if (expectedCode == null) {

                // Valid messages must reach the business handler
                assertEquals(
                    ClientHandler.MessageResult.SUCCESS,
                    result
                );

                assertEquals(
                    "S-001",
                    forwardedSensorId.get()
                );

                ProtocolMessage validated =
                    forwardedMessage.get();

                assertNotNull(validated);

                assertEquals(
                    MessageType.SENSOR_DATA,
                    validated.type()
                );

                assertEquals(
                    "2",
                    validated.id()
                );

                assertEquals(
                    Instant.parse(
                        MAPPER.readTree(json)
                            .path("ts").asText()
                    ),
                    validated.ts()
                );

            } else {

                // Rejected messages must not reach business logic
                assertNull(forwardedSensorId.get());
                assertNull(forwardedMessage.get());

                JsonNode response =
                    MAPPER.readTree(output.toByteArray());

                assertNotNull(response);

                assertEquals(
                    "ERROR",
                    response.path("type").asText()
                );

                assertEquals(
                    NOW.toString(),
                    response.path("ts").asText()
                );

                JsonNode payload =
                    response.path("payload");

                assertEquals(
                    expectedCode,
                    payload.path("code").asText()
                );

                assertTrue(
                    payload.path("fatal").isBoolean()
                );

                assertEquals(
                    expectedFatal,
                    payload.path("fatal").asBoolean()
                );

                assertEquals(
                    expectedFatal
                        ? ClientHandler.MessageResult.CLOSE
                        : ClientHandler.MessageResult.RETRY,
                    result
                );
            }
        }
    }

    private static String message(
        int version,
        String type,
        String id,
        String timestamp,
        String payload
    ) {

        String idField = id == null
            ? ""
            : "\"id\":\"" + id + "\",";

        return """
            {"v":%d,"type":"%s",%s"ts":"%s","payload":%s}
            """.formatted(
            version,
            type,
            idField,
            timestamp,
            payload.strip()
        ).strip();
    }
}
