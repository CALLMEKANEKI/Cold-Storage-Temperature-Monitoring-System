package com.coldstorage.server.protocol;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MessageParserTest {

    private final MessageParser parser = new MessageParser();

    private static final String VALID_AUTH = """
        {"v":1,"type":"AUTH","id":"1","ts":"2026-12-21T08:30:00Z","payload":{"sensorId":"S-001","token":"demo-token-s001"}}
        """.strip();

    @Test
    void parsesValidAuth() throws ProtocolException {
        ProtocolMessage message = parse(VALID_AUTH);

        assertEquals(1, message.version());
        assertEquals(MessageType.AUTH, message.type());
        assertEquals("1", message.id());

        assertEquals(
            Instant.parse("2026-12-21T08:30:00Z"),
            message.ts()
        );

        assertEquals(
            "S-001",
            message.payload().path("sensorId").asText()
        );
    }

    @Test
    void rejectsInvalidJson() {
        assertError(
            "hello",
            ErrorCode.INVALID_JSON,
            false,
            null
        );
    }

    @Test
    void rejectsEmptyMessage() {
        assertError(
            "",
            ErrorCode.INVALID_JSON,
            false,
            null
        );
    }

    @Test
    void rejectsInvalidUtf8() {
        byte[] invalidUtf8 = {
            (byte) 0xC3,
            (byte) 0x28
        };

        ProtocolException exception = assertThrows(
            ProtocolException.class,
            () -> parser.parse(invalidUtf8)
        );

        assertEquals(
            ErrorCode.INVALID_JSON,
            exception.getCode()
        );

        assertEquals(false, exception.isFatal());
    }

    @Test
    void rejectsTrailingJson() {
        assertError(
            VALID_AUTH + "{}",
            ErrorCode.INVALID_JSON,
            false,
            null
        );
    }

    @Test
    void rejectsMissingId() {
        String message = VALID_AUTH.replace(
            "\"id\":\"1\",",
            ""
        );

        assertError(
            message,
            ErrorCode.INVALID_MESSAGE,
            false,
            null
        );
    }

    @Test
    void rejectsVersionAsString() {
        String message = VALID_AUTH.replace(
            "\"v\":1",
            "\"v\":\"1\""
        );

        assertError(
            message,
            ErrorCode.INVALID_MESSAGE,
            false,
            "1"
        );
    }

    @Test
    void rejectsInvalidTimestampFormat() {
        String message = VALID_AUTH.replace(
            "2026-12-21T08:30:00Z",
            "invalid-time"
        );

        assertError(
            message,
            ErrorCode.INVALID_MESSAGE,
            false,
            "1"
        );
    }

    @Test
    void rejectsUnsupportedVersion() {
        String message = VALID_AUTH.replace(
            "\"v\":1",
            "\"v\":2"
        );

        assertError(
            message,
            ErrorCode.UNSUPPORTED_VERSION,
            true,
            "1"
        );
    }

    @Test
    void rejectsUnknownMessageType() {
        String message = VALID_AUTH.replace(
            "\"type\":\"AUTH\"",
            "\"type\":\"FOO\""
        );

        assertError(
            message,
            ErrorCode.UNKNOWN_TYPE,
            false,
            "1"
        );
    }

    @Test
    void acceptsExactly4096Bytes()
        throws ProtocolException {

        String message = VALID_AUTH + " ".repeat(
            4096 - VALID_AUTH.length()
        );

        assertEquals(
            4096,
            message.getBytes(StandardCharsets.UTF_8).length
        );

        assertEquals(
            MessageType.AUTH,
            parse(message).type()
        );
    }

    @Test
    void rejectsMessageOver4096Bytes() {
        String message = VALID_AUTH + " ".repeat(
            4097 - VALID_AUTH.length()
        );

        assertError(
            message,
            ErrorCode.INVALID_MESSAGE,
            true,
            null
        );
    }

    @Test
    void preservesDecimalPrecision()
        throws ProtocolException {

        String json = """
            {"v":1,"type":"SENSOR_DATA","id":"2","ts":"2026-12-21T08:30:02Z","payload":{"temperature":-18.1234567890123456789}}
            """.strip();

        ProtocolMessage message = parse(json);

        assertEquals(
            new BigDecimal("-18.1234567890123456789"),
            message.payload()
                .path("temperature")
                .decimalValue()
        );
    }

    private ProtocolMessage parse(String json)
        throws ProtocolException {

        return parser.parse(
            json.getBytes(StandardCharsets.UTF_8)
        );
    }

    private void assertError(
        String json,
        ErrorCode expectedCode,
        boolean expectedFatal,
        String expectedRefId
    ) {
        ProtocolException exception = assertThrows(
            ProtocolException.class,
            () -> parse(json)
        );

        assertEquals(expectedCode, exception.getCode());
        assertEquals(expectedFatal, exception.isFatal());

        assertEquals(
            Optional.ofNullable(expectedRefId),
            exception.getRefId()
        );
    }
}
