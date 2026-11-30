package com.biorxiv.bot;

import java.time.Duration;

/**
 * Outcome of {@link TelegramSender#send}. Command replies only need {@link #sent()}; notification delivery uses the
 * failure kind to decide between counting a failed attempt and stopping the run until later.
 */
public sealed interface SendResult {

    SendResult SENT = new Sent();

    default boolean sent() {
        return this instanceof Sent;
    }

    /** Telegram accepted the call. */
    record Sent() implements SendResult {
    }

    /** 403: the user blocked the bot or deleted their account. The sender has already deactivated them. */
    record Blocked(String error) implements SendResult {
    }

    /** Telegram refused this call (other 4xx, e.g. a malformed message); sending it again won't help. */
    record Rejected(String error) implements SendResult {
    }

    /** 429: too many requests; Telegram says how long to wait ({@code null} if it didn't). */
    record RateLimited(String error, Duration retryAfter) implements SendResult {
    }

    /** Network error or Telegram 5xx: nothing wrong with this call, Telegram just can't be reached right now. */
    record Unavailable(String error) implements SendResult {
    }
}
