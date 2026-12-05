package dev.pi.api.schedule;

import java.util.concurrent.CompletableFuture;

public interface Scheduler {

    void onServer(Runnable task);

    void onServerLater(int delayTicks, Runnable task);

    RepeatingTask repeatOnServer(int intervalTicks, Runnable task);

    CompletableFuture<Void> async(Runnable task);

    void cancelAll(Object owner);

    interface RepeatingTask {

        void cancel();

        boolean isRunning();
    }
}