package com.coldstorage.server.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;

public final class MessageValidator {

    private static final BigDecimal MIN_TEMPERATURE =
        new BigDecimal("-60");

    private static final BigDecimal MAX_TEMPERATURE =
        new BigDecimal("60");

    private static final BigDecimal MIN_HUMIDITY =
        BigDecimal.ZERO;

    private static final BigDecimal MAX_HUMIDITY =
        new BigDecimal("100");

    private static final int MAX_SENSOR_ID_LENGTH = 32;

    private static final long MAX_PAST_SECONDS = 3600;
    private static final long MAX_FUTURE_SECONDS = 300;

    public ProtocolMessage validate(
        ParsedMessage message,
        boolean authenticated,
        Instant now
    ) throws ProtocolException {

        // Step 6: Validate authentication state
        if (!authenticated
            && message.type() != MessageType.AUTH) {

            throw new ProtocolException(
                ErrorCode.UNAUTHENTICATED,
                "AUTH is required",
                message.id(),
                true
            );
        }

        // Step 6b: Reject repeated AUTH
        if (authenticated
            && message.type() == MessageType.AUTH) {

            throw error(
                message,
                ErrorCode.INVALID_MESSAGE,
                "AUTH must be the first message"
            );
        }

        // Step 6b: Reject server-only message types
        if (message.type() == MessageType.AUTH_ACK
            || message.type() == MessageType.ACK
            || message.type() == MessageType.ERROR) {

            throw error(
                message,
                ErrorCode.INVALID_MESSAGE,
                "Message type is not allowed from client"
            );
        }

        // Step 7: Validate payload by message type
        switch (message.type()) {

            case AUTH -> validateAuth(message);

            case SENSOR_DATA ->
                validateSensorData(message);

            case HEARTBEAT -> {
                // No additional payload fields required
            }

            case AUTH_ACK, ACK, ERROR ->
                throw error(
                    message,
                    ErrorCode.INVALID_MESSAGE,
                    "Message type is not allowed from client"
                );
        }

        // Step 7: Validate timestamp format
        Instant timestamp = parseTimestamp(message);

        JsonNode payload = message.payload();

        // Step 8: Validate SENSOR_DATA timestamp window
        if (message.type() == MessageType.SENSOR_DATA) {

            validateTimestampWindow(
                message,
                timestamp,
                now
            );

            // Apply default doorOpen value
            if (!payload.has("doorOpen")) {

                ObjectNode normalizedPayload =
                    payload.deepCopy();

                normalizedPayload.put("doorOpen", false);

                payload = normalizedPayload;
            }
        }

        return new ProtocolMessage(
            message.version(),
            message.type(),
            message.id(),
            timestamp,
            payload
        );
    }

    private void validateAuth(ParsedMessage message)
        throws ProtocolException {

        JsonNode payload = message.payload();

        if (!payload.path("sensorId").isTextual()
            || !payload.path("token").isTextual()
            || payload.path("sensorId").asText().length()
            > MAX_SENSOR_ID_LENGTH
            || (payload.has("client")
            && !payload.path("client").isTextual())) {

            throw error(
                message,
                ErrorCode.INVALID_MESSAGE,
                "Invalid AUTH payload"
            );
        }
    }

    private void validateSensorData(
        ParsedMessage message
    ) throws ProtocolException {

        JsonNode payload = message.payload();

        // temperature có mặt nhưng null/không phải số -> INVALID_VALUE (DATA_ANOMALY)
        if (payload.has("temperature")
            && !payload.path("temperature").isNumber()) {

            throw new ProtocolException(
                ErrorCode.INVALID_MESSAGE,
                "Invalid SENSOR_DATA payload",
                message.id(),
                false,
                new ProtocolException.Anomaly(
                    ProtocolException.Reason.INVALID_VALUE,
                    null
                )
            );
        }

        // Validate field types
        if (!payload.path("temperature").isNumber()
            || (payload.has("humidity")
            && !payload.path("humidity").isNumber())
            || (payload.has("doorOpen")
            && !payload.path("doorOpen").isBoolean())) {

            throw error(
                message,
                ErrorCode.INVALID_MESSAGE,
                "Invalid SENSOR_DATA payload"
            );
        }

        // Validate temperature range
        BigDecimal temperature =
            payload.path("temperature").decimalValue();

        if (temperature.compareTo(MIN_TEMPERATURE) < 0
            || temperature.compareTo(MAX_TEMPERATURE) > 0) {

            throw new ProtocolException(
                ErrorCode.VALUE_OUT_OF_RANGE,
                "Temperature must be between -60 and 60",
                message.id(),
                false,
                new ProtocolException.Anomaly(
                    ProtocolException.Reason.OUT_OF_RANGE,
                    temperature
                )
            );
        }

        // Validate optional humidity range
        if (payload.has("humidity")) {

            BigDecimal humidity =
                payload.path("humidity").decimalValue();

            if (humidity.compareTo(MIN_HUMIDITY) < 0
                || humidity.compareTo(MAX_HUMIDITY) > 0) {

                throw error(
                    message,
                    ErrorCode.VALUE_OUT_OF_RANGE,
                    "Humidity must be between 0 and 100"
                );
            }
        }
    }

    private Instant parseTimestamp(
        ParsedMessage message
    ) throws ProtocolException {

        String timestamp = message.ts();

        try {

            if (!timestamp.endsWith("Z")) {

                throw new DateTimeParseException(
                    "UTC timestamp required",
                    timestamp,
                    0
                );
            }

            return Instant.parse(timestamp);

        } catch (DateTimeParseException e) {

            throw error(
                message,
                ErrorCode.INVALID_MESSAGE,
                "Invalid timestamp format"
            );
        }
    }

    private void validateTimestampWindow(
        ParsedMessage message,
        Instant timestamp,
        Instant now
    ) throws ProtocolException {

        Instant oldest =
            now.minusSeconds(MAX_PAST_SECONDS);

        Instant newest =
            now.plusSeconds(MAX_FUTURE_SECONDS);

        if (timestamp.isBefore(oldest)
            || timestamp.isAfter(newest)) {

            throw error(
                message,
                ErrorCode.INVALID_TIMESTAMP,
                "Timestamp is outside the allowed range"
            );
        }
    }

    private ProtocolException error(
        ParsedMessage message,
        ErrorCode code,
        String description
    ) {
        return new ProtocolException(
            code,
            description,
            message.id(),
            false
        );
    }
}
