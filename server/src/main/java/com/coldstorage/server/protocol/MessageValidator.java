package com.coldstorage.server.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.time.Instant;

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
        ProtocolMessage message,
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

        // Step 7: Validate payload by message type
        return switch (message.type()) {
            case AUTH -> {
                if (authenticated) {
                    throw error(
                        message,
                        ErrorCode.INVALID_MESSAGE,
                        "AUTH must be the first message"
                    );
                }

                validateAuth(message);
                yield message;
            }

            case SENSOR_DATA ->
                validateSensorData(message, now);

            case HEARTBEAT -> message;

            case AUTH_ACK, ACK, ERROR ->
                throw error(
                    message,
                    ErrorCode.INVALID_MESSAGE,
                    "Message type is not allowed from client"
                );
        };
    }

    private void validateAuth(ProtocolMessage message)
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

    private ProtocolMessage validateSensorData(
        ProtocolMessage message,
        Instant now
    ) throws ProtocolException {

        JsonNode payload = message.payload();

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

            throw error(
                message,
                ErrorCode.VALUE_OUT_OF_RANGE,
                "Temperature must be between -60 and 60"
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

        // Step 8: Validate measurement timestamp
        Instant oldest = now.minusSeconds(MAX_PAST_SECONDS);
        Instant newest = now.plusSeconds(MAX_FUTURE_SECONDS);

        if (message.ts().isBefore(oldest)
            || message.ts().isAfter(newest)) {

            throw error(
                message,
                ErrorCode.INVALID_TIMESTAMP,
                "Timestamp is outside the allowed range"
            );
        }

        // Apply default doorOpen value
        if (!payload.has("doorOpen")) {

            ObjectNode normalizedPayload =
                payload.deepCopy();

            normalizedPayload.put("doorOpen", false);

            return new ProtocolMessage(
                message.version(),
                message.type(),
                message.id(),
                message.ts(),
                normalizedPayload
            );
        }

        return message;
    }

    private ProtocolException error(
        ProtocolMessage message,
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
