package com.coldstorage.server.protocol;

import java.util.Optional;

public final class ProtocolException extends Exception {

    private final ErrorCode code;
    private final String refId;
    private final boolean fatal;
    private final Anomaly anomaly;

    /** Số đo bị từ chối do bất thường dữ liệu (T4). value có thể null. */
    public record Anomaly(
        Reason reason,
        java.math.BigDecimal value
    ) {
    }

    public enum Reason {
        OUT_OF_RANGE,
        INVALID_VALUE
    }

    public ProtocolException(
        ErrorCode code,
        String message,
        String refId,
        boolean fatal
    ) {
        this(code, message, refId, fatal, null);
    }

    public ProtocolException(
        ErrorCode code,
        String message,
        String refId,
        boolean fatal,
        Anomaly anomaly
    ) {
        super(message);
        this.anomaly = anomaly;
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

    public Optional<Anomaly> getAnomaly() {
        return Optional.ofNullable(anomaly);
    }
}
