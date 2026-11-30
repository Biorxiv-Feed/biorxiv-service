package com.biorxiv.bot;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SendThrottleTests {

    /** Fake time: sleeping advances it exactly. */
    private long now = 1_000_000_000L;
    private final List<Duration> sleeps = new ArrayList<>();
    private final SendThrottle throttle = new SendThrottle(Duration.ofMillis(40), Duration.ofSeconds(1),
            () -> now, duration -> {
        sleeps.add(duration);
        now += duration.toNanos();
    });

    @Test
    void spacesMessagesOverallAndPerChat() throws InterruptedException {
        throttle.awaitTurn(1);   // first message: no wait
        throttle.awaitTurn(2);   // other chat: overall gap only
        throttle.awaitTurn(1);   // same chat again: waits out the per-chat second

        assertThat(sleeps).containsExactly(Duration.ofMillis(40), Duration.ofMillis(960));
    }

    @Test
    void noWaitOnceEnoughTimeHasPassed() throws InterruptedException {
        throttle.awaitTurn(1);
        now += Duration.ofSeconds(2).toNanos();
        throttle.awaitTurn(1);

        assertThat(sleeps).isEmpty();
    }
}
