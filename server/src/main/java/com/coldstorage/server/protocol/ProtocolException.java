package com.coldstorage.server.protocol;

import java.util.Optional;

public final class ProtocolException extends Exception {

    private final ErrorCode code;
    private final String refId;
    private final boolean fatal;

    public ProtocolException(
        ErrorCode code,
        String message,
        String refId,
        boolean fatal
    ) {
        super(message);
        this.code = code;
        this.refId = refId;
        this.fatal = fatal;
    }

    public ErrorCode getCode() {
        return code;
    }

    public Optional<String> getRefId() {
        return Optional.ofNullable(refId);
    }

    public boolean isFatal() {
        return fatal;
    }
}
