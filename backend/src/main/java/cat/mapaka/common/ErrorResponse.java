package cat.mapaka.common;

import java.time.Instant;

/** `retryAfterMinutes` només ve informat en els bloquejos temporals (423). */
public record ErrorResponse(
        Instant timestamp, int status, String code, String message, String path, Long retryAfterMinutes) {

    public ErrorResponse(Instant timestamp, int status, String code, String message, String path) {
        this(timestamp, status, code, message, path, null);
    }
}
