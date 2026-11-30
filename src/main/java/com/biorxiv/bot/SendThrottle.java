package com.biorxiv.bot;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Spaces out messages to stay under Telegram's rate limits: a minimum gap between any two messages (overall rate)
 * and a longer one between two messages to the same chat. Single-threaded; one instance per delivery run.
 */
final class SendThrottle {

    /** Waits; replaceable in tests. */
    @FunctionalInterface
    interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    static final Sleeper THREAD_SLEEP = duration -> Thread.sleep(duration);

    private final long globalIntervalNanos;
    private final long perChatIntervalNanos;
    private final LongSupplier nanoTime;
    private final Sleeper sleeper;

    private Long lastSend;
    private final Map<Long, Long> lastSendPerChat = new HashMap<>();

    SendThrottle(Duration globalInterval, Duration perChatInterval, LongSupplier nanoTime, Sleeper sleeper) {
        this.globalIntervalNanos = globalInterval.toNanos();
        this.perChatIntervalNanos = perChatInterval.toNanos();
        this.nanoTime = nanoTime;
        this.sleeper = sleeper;
    }

    /** Blocks until a message to {@code chatId} may go out, and records it as sent now. */
    void awaitTurn(long chatId) throws InterruptedException {
        long now = nanoTime.getAsLong();
        long earliest = now;
        if (lastSend != null) {
            earliest = Math.max(earliest, lastSend + globalIntervalNanos);
        }
        Long lastToChat = lastSendPerChat.get(chatId);
        if (lastToChat != null) {
            earliest = Math.max(earliest, lastToChat + perChatIntervalNanos);
        }
        if (earliest > now) {
            sleeper.sleep(Duration.ofNanos(earliest - now));
            now = Math.max(nanoTime.getAsLong(), earliest);
        }
        lastSend = now;
        lastSendPerChat.put(chatId, now);
    }
}
