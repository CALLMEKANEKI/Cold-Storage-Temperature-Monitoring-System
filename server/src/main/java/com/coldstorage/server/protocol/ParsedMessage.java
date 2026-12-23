package com.coldstorage.server.protocol;

import com.fasterxml.jackson.databind.JsonNode;

public record ParsedMessage(
    int version,
    MessageType type,
    String id,
    String ts,
    JsonNode payload
) {
}
