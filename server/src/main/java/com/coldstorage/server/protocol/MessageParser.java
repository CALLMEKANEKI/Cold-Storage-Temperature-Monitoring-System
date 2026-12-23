package com.coldstorage.server.protocol;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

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

    public ParsedMessage parse(byte[] data)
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

        // Step 3: Validate envelope field types
        String refId = message.path("id").isTextual()
            ? message.path("id").asText()
            : null;

        if (!message.isObject()
            || !message.path("v").isIntegralNumber()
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

        // Step 4: Validate protocol version
        if (!BigInteger.valueOf(PROTOCOL_VERSION)
            .equals(message.path("v").bigIntegerValue())) {

            throw new ProtocolException(
                ErrorCode.UNSUPPORTED_VERSION,
                "Unsupported protocol version",
                refId,
                true
            );
        }

        int version = PROTOCOL_VERSION;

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

        return new ParsedMessage(
            version,
            type,
            refId,
            message.path("ts").asText(),
            message.path("payload")
        );
    }
}
