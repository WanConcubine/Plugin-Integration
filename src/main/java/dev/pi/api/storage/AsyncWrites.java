package dev.pi.api.storage;

import dev.pi.api.PiLogger;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class AsyncWrites {

    private static final int MAX_ATTEMPTS = 3;

    private AsyncWrites() {
    }

    public static void submit(PiLogger logger, String description, Supplier<CompletableFuture<Void>> write) {
        submit(logger, description, write, 1);
    }

    private static void submit(PiLogger logger, String description,
                               Supplier<CompletableFuture<Void>> write, int attempt) {
        CompletableFuture<Void> future;
        try {
            future = write.get();
        } catch (RuntimeException ex) {
            retry(logger, description, write, attempt, ex);
            return;
        }
        if (future == null) {
            return;
        }
        future.whenComplete((ignored, error) -> {
            if (error != null) {
                retry(logger, description, write, attempt, error);
            }
        });
    }

    private static void retry(PiLogger logger, String description, Supplier<CompletableFuture<Void>> write,
                              int attempt, Throwable error) {
        if (attempt < MAX_ATTEMPTS) {
            CompletableFuture.delayedExecutor(200L * attempt, TimeUnit.MILLISECONDS)
                    .execute(() -> submit(logger, description, write, attempt + 1));
            return;
        }
        if (logger != null) {
            logger.error("failed to persist " + description + " after " + attempt + " attempts", error);
        }
    }
}
