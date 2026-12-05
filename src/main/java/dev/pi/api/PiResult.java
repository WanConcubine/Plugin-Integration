package dev.pi.api;

public record PiResult<T>(boolean ok, T value, ErrorCode error, String message) {

    public static <T> PiResult<T> ok(T value) {
        return new PiResult<>(true, value, null, null);
    }

    public static <T> PiResult<T> fail(ErrorCode error, String message) {
        return new PiResult<>(false, null, error, message);
    }
}