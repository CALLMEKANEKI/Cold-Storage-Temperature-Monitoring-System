package com.coldstorage.server.protocol;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;

public record ProtocolMessage(
    int version,
    MessageType type,
    String id,
    Instant ts,
    JsonNode payload
) {
}
