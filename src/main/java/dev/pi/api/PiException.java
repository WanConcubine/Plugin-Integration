package dev.pi.api;

public final class PiException extends RuntimeException {

    private final ErrorCode code;

    public PiException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public PiException(ErrorCode code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}