package dev.pi.api.storage;

import dev.pi.api.PiLogger;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AsyncWritesTest {

    @Test
    void retriesUntilSuccess() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        CompletableFuture<Void> done = new CompletableFuture<>();
        AsyncWrites.submit(new RecordingLogger(null), "retry-success", () -> {
            if (attempts.incrementAndGet() < 3) {
                return CompletableFuture.failedFuture(new IllegalStateException("boom"));
            }
            done.complete(null);
            return CompletableFuture.completedFuture(null);
        });
        done.get(3, TimeUnit.SECONDS);
        assertEquals(3, attempts.get());
    }

    @Test
    void logsAfterMaxAttempts() throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        CountDownLatch logged = new CountDownLatch(1);
        RecordingLogger logger = new RecordingLogger(logged::countDown);
        AsyncWrites.submit(logger, "always-fail", () -> {
            attempts.incrementAndGet();
            return CompletableFuture.failedFuture(new IllegalStateException("boom"));
        });
        assertTrue(logged.await(3, TimeUnit.SECONDS));
        assertEquals(3, attempts.get());
        assertNotNull(logger.error.get());
    }

    private static final class RecordingLogger implements PiLogger {
        private Runnable onError;
        private final AtomicReference<Throwable> error = new AtomicReference<>();

        RecordingLogger(Runnable onError) {
            this.onError = onError;
        }

        @Override
        public void info(String message, Object... args) {
        }

        @Override
        public void warn(String message, Object... args) {
        }

        @Override
        public void error(String message, Object... args) {
        }

        @Override
        public void error(String message, Throwable throwable) {
            error.set(throwable);
            if (onError != null) {
                onError.run();
            }
        }
    }
}
