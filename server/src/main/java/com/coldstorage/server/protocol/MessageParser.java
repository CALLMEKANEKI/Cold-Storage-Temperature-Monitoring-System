package com.coldstorage.server.protocol;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;

public final class MessageParser {

    private static final int MAX_LINE_BYTES = 4096;
    private static final int PROTOCOL_VERSION = 1;

    private static final ObjectMapper MAPPER =
        new ObjectMapper()
            .enable(
                DeserializationFeature.FAIL_ON_TRAILING_TOKENS
            )
            .enable(
                DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS
            );

    public ProtocolMessage parse(byte[] data)
        throws ProtocolException {

        // Step 1: Validate message length
        if (data.length > MAX_LINE_BYTES) {
            throw new ProtocolException(
                ErrorCode.INVALID_MESSAGE,
                "Message exceeds 4096 bytes",
                null,
                true
            );
        }

        // Step 2: Decode UTF-8 and parse JSON
        JsonNode message;

        try {
            String json = StandardCharsets.UTF_8
                .newDecoder()
                .decode(ByteBuffer.wrap(data))
                .toString();

            message = MAPPER.readTree(json);

        } catch (JsonProcessingException |
                 CharacterCodingException e) {

            throw new ProtocolException(
                ErrorCode.INVALID_JSON,
                "Invalid JSON",
                null,
                false
            );
        }

        if (message == null || message.isMissingNode()) {
            throw new ProtocolException(
                ErrorCode.INVALID_JSON,
                "Empty JSON message",
                null,
                false
            );
        }

        // Step 3: Validate envelope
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

            throw new ProtocolException(
                ErrorCode.INVALID_MESSAGE,
                "Invalid message envelope",
                refId,
                false
            );
        }

        String timestamp = message.path("ts").asText();
        Instant ts;

        try {
            if (!timestamp.endsWith("Z")) {
                throw new DateTimeParseException(
                    "UTC timestamp required",
                    timestamp,
                    0
                );
            }

            ts = Instant.parse(timestamp);

        } catch (DateTimeParseException e) {
            throw new ProtocolException(
                ErrorCode.INVALID_MESSAGE,
                "Invalid timestamp format",
                refId,
                false
            );
        }

        // Step 4: Validate protocol version
        int version = message.path("v").asInt();

        if (version != PROTOCOL_VERSION) {
            throw new ProtocolException(
                ErrorCode.UNSUPPORTED_VERSION,
                "Unsupported protocol version",
                refId,
                true
            );
        }

        // Step 5: Validate message type
        MessageType type;

        try {
            type = MessageType.valueOf(
                message.path("type").asText()
            );

        } catch (IllegalArgumentException e) {
            throw new ProtocolException(
                ErrorCode.UNKNOWN_TYPE,
                "Unknown message type",
                refId,
                false
            );
        }

        return new ProtocolMessage(
            version,
            type,
            refId,
            ts,
            message.path("payload")
        );
    }
}
