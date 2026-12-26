package com.coldstorage.server.protocol;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageValidatorTest {

    private static final Clock CLOCK = Clock.fixed(
        Instant.parse("2026-12-21T08:30:00Z"),
        ZoneOffset.UTC
    );

    private static final Instant NOW =
        CLOCK.instant();

    private final MessageParser parser = new MessageParser();

    private final MessageValidator validator =
        new MessageValidator();

    @Test
    void acceptsValidAuth() throws ProtocolException {

        ProtocolMessage message = validate(
            MessageType.AUTH,
            """
            {"sensorId":"S-001","token":"test-token"}
            """,
            false,
            NOW
        );

        assertEquals(MessageType.AUTH, message.type());
    }

    @Test
    void rejectsAuthMissingToken() {

        assertError(
            MessageType.AUTH,
            """
            {"sensorId":"S-001"}
            """,
            false,
            NOW,
            ErrorCode.INVALID_MESSAGE,
            false
        );
    }

    @Test
    void rejectsSensorIdTooLong() {

        String payload = """
            {"sensorId":"%s","token":"test-token"}
            """.formatted("A".repeat(33));

        assertError(
            MessageType.AUTH,
            payload,
            false,
            NOW,
            ErrorCode.INVALID_MESSAGE,
            false
        );
    }

    @Test
    void rejectsInvalidClientField() {

        assertError(
            MessageType.AUTH,
            """
            {"sensorId":"S-001","token":"test-token","client":123}
            """,
            false,
            NOW,
            ErrorCode.INVALID_MESSAGE,
            false
        );
    }

    @Test
    void rejectsSensorDataBeforeAuth() {

        assertError(
            MessageType.SENSOR_DATA,
            """
            {"temperature":-18.4}
            """,
            false,
            NOW,
            ErrorCode.UNAUTHENTICATED,
            true
        );
    }

    @Test
    void rejectsHeartbeatBeforeAuth() {

        assertError(
            MessageType.HEARTBEAT,
            "{}",
            false,
            NOW,
            ErrorCode.UNAUTHENTICATED,
            true
        );
    }

    @Test
    void acceptsHeartbeatAfterAuth()
        throws ProtocolException {

        ProtocolMessage message = validate(
            MessageType.HEARTBEAT,
            "{}",
            true,
            NOW
        );

        assertEquals(MessageType.HEARTBEAT, message.type());
    }

    @Test
    void acceptsValidSensorData()
        throws ProtocolException {

        ProtocolMessage message = validate(
            MessageType.SENSOR_DATA,
            """
            {"temperature":-18.4,"humidity":62.5,"doorOpen":true}
            """,
            true,
            NOW
        );

        assertEquals(
            new BigDecimal("-18.4"),
            message.payload().path("temperature").decimalValue()
        );

        assertEquals(
            new BigDecimal("62.5"),
            message.payload().path("humidity").decimalValue()
        );

        assertTrue(
            message.payload().path("doorOpen").asBoolean()
        );
    }

    @Test
    void defaultsDoorOpenToFalse()
        throws ProtocolException {

        ProtocolMessage message = validate(
            MessageType.SENSOR_DATA,
            """
            {"temperature":-18.4}
            """,
            true,
            NOW
        );

        assertTrue(message.payload().has("doorOpen"));

        assertFalse(
            message.payload().path("doorOpen").asBoolean()
        );
    }

    @Test
    void rejectsMissingTemperature() {

        assertError(
            MessageType.SENSOR_DATA,
            "{}",
            true,
            NOW,
            ErrorCode.INVALID_MESSAGE,
            false
        );
    }

    @Test
    void rejectsInvalidTemperatureTypes() {

        for (String payload : new String[] {
            "{\"temperature\":\"abc\"}",
            "{\"temperature\":\"-18.4\"}",
            "{\"temperature\":null}"
        }) {
            assertError(
                MessageType.SENSOR_DATA,
                payload,
                true,
                NOW,
                ErrorCode.INVALID_MESSAGE,
                false
            );
        }
    }

    @Test
    void rejectsInvalidHumidityTypes() {

        for (String payload : new String[] {
            "{\"temperature\":-18.4,\"humidity\":\"62.5\"}",
            "{\"temperature\":-18.4,\"humidity\":null}"
        }) {
            assertError(
                MessageType.SENSOR_DATA,
                payload,
                true,
                NOW,
                ErrorCode.INVALID_MESSAGE,
                false
            );
        }
    }

    @Test
    void rejectsInvalidDoorOpen() {

        assertError(
            MessageType.SENSOR_DATA,
            """
            {"temperature":-18.4,"doorOpen":"false"}
            """,
            true,
            NOW,
            ErrorCode.INVALID_MESSAGE,
            false
        );
    }

    @Test
    void acceptsTemperatureBoundaries()
        throws ProtocolException {

        for (int temperature : new int[] {-60, 60}) {

            ProtocolMessage message = validate(
                MessageType.SENSOR_DATA,
                """
                {"temperature":%d}
                """.formatted(temperature),
                true,
                NOW
            );

            assertEquals(
                temperature,
                message.payload().path("temperature").asInt()
            );
        }
    }

    @Test
    void rejectsTemperatureOutOfRange() {

        for (int temperature : new int[] {-61, 61, 75}) {

            assertError(
                MessageType.SENSOR_DATA,
                """
                {"temperature":%d}
                """.formatted(temperature),
                true,
                NOW,
                ErrorCode.VALUE_OUT_OF_RANGE,
                false
            );
        }
    }

    @Test
    void outOfRangeCarriesAnomalyInfo() {

        ProtocolException e = assertThrows(
            ProtocolException.class,
            () -> validate(
                MessageType.SENSOR_DATA,
                """
                {"temperature":75}
                """,
                true,
                NOW
            )
        );

        assertEquals(ErrorCode.VALUE_OUT_OF_RANGE, e.getCode());
        assertEquals(
            ProtocolException.Reason.OUT_OF_RANGE,
            e.getAnomaly().orElseThrow().reason()
        );
        assertEquals(
            new BigDecimal("75"),
            e.getAnomaly().orElseThrow().value()
        );
    }

    @Test
    void nonNumericTemperatureIsInvalidValueAnomaly() {

        for (String raw : new String[] {"\"abc\"", "null", "true"}) {

            ProtocolException e = assertThrows(
                ProtocolException.class,
                () -> validate(
                    MessageType.SENSOR_DATA,
                    "{\"temperature\":" + raw + "}",
                    true,
                    NOW
                )
            );

            assertEquals(ErrorCode.INVALID_MESSAGE, e.getCode());
            assertEquals(
                ProtocolException.Reason.INVALID_VALUE,
                e.getAnomaly().orElseThrow().reason()
            );
        }
    }

    @Test
    void missingTemperatureIsPlainInvalidMessage() {

        ProtocolException e = assertThrows(
            ProtocolException.class,
            () -> validate(
                MessageType.SENSOR_DATA,
                "{\"humidity\":50}",
                true,
                NOW
            )
        );

        assertEquals(ErrorCode.INVALID_MESSAGE, e.getCode());
        assertTrue(e.getAnomaly().isEmpty());
    }

    @Test
    void acceptsHumidityBoundaries()
        throws ProtocolException {

        for (int humidity : new int[] {0, 100}) {

            ProtocolMessage message = validate(
                MessageType.SENSOR_DATA,
                """
                {"temperature":-18.4,"humidity":%d}
                """.formatted(humidity),
                true,
                NOW
            );

            assertEquals(
                humidity,
                message.payload().path("humidity").asInt()
            );
        }
    }

    @Test
    void rejectsHumidityOutOfRange() {

        for (int humidity : new int[] {-1, 101}) {

            assertError(
                MessageType.SENSOR_DATA,
                """
                {"temperature":-18.4,"humidity":%d}
                """.formatted(humidity),
                true,
                NOW,
                ErrorCode.VALUE_OUT_OF_RANGE,
                false
            );
        }
    }

    @Test
    void acceptsTimestampBoundaries()
        throws ProtocolException {

        for (Instant timestamp : new Instant[] {
            NOW.minusSeconds(3600),
            NOW.plusSeconds(300)
        }) {

            ProtocolMessage message = validate(
                MessageType.SENSOR_DATA,
                """
                {"temperature":-18.4}
                """,
                true,
                timestamp
            );

            assertEquals(timestamp, message.ts());
        }
    }

    @Test
    void rejectsTimestampTooOld() {

        assertError(
            MessageType.SENSOR_DATA,
            """
            {"temperature":-18.4}
            """,
            true,
            NOW.minusSeconds(7200),
            ErrorCode.INVALID_TIMESTAMP,
            false
        );
    }

    @Test
    void rejectsTimestampTooFarInFuture() {

        assertError(
            MessageType.SENSOR_DATA,
            """
            {"temperature":-18.4}
            """,
            true,
            NOW.plusSeconds(301),
            ErrorCode.INVALID_TIMESTAMP,
            false
        );
    }

    private ProtocolMessage validate(
        MessageType type,
        String payload,
        boolean authenticated,
        Instant timestamp
    ) throws ProtocolException {

        String json = """
            {"v":1,"type":"%s","id":"2","ts":"%s","payload":%s}
            """.formatted(
            type.name(),
            timestamp,
            payload.strip()
        );

        ParsedMessage message = parser.parse(
            json.strip().getBytes(StandardCharsets.UTF_8)
        );

        return validator.validate(
            message,
            authenticated,
            NOW
        );
    }

    private void assertError(
        MessageType type,
        String payload,
        boolean authenticated,
        Instant timestamp,
        ErrorCode expectedCode,
        boolean expectedFatal
    ) {

        ProtocolException exception = assertThrows(
            ProtocolException.class,
            () -> validate(
                type,
                payload,
                authenticated,
                timestamp
            )
        );

        assertEquals(expectedCode, exception.getCode());
        assertEquals(expectedFatal, exception.isFatal());

        assertEquals(
            Optional.of("2"),
            exception.getRefId()
        );
    }
}
