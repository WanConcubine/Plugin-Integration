package dev.pi.api.schedule;

import java.util.concurrent.CompletableFuture;

public interface Scheduler {

    void onServer(Runnable task);

    void onServerLater(Object owner, int delayTicks, Runnable task);

    RepeatingTask repeatOnServer(Object owner, int intervalTicks, Runnable task);

    CompletableFuture<Void> async(Runnable task);

    void cancelAll(Object owner);

    interface RepeatingTask {

        void cancel();

        boolean isRunning();
    }
}