package com.coldstorage.server.tcp;

import com.coldstorage.server.protocol.ProtocolMessage;

@FunctionalInterface
public interface ValidatedMessageHandler {

    void handle(
        String sensorId,
        ProtocolMessage message
    );
}
