package com.biorxiv.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * {@code telegram.delivery.*} settings: the job that sends {@code PENDING} notifications. It runs only while the bot
 * is on ({@code telegram.bot.enabled}). Defaults live in {@code application.yaml}.
 *
 * @param enabled           whether the scheduled delivery runs
 * @param initialDelay      wait after startup before the first run
 * @param interval          pause between the end of one run and the start of the next; failed sends are retried
 *                          on later runs
 * @param batchSize         notifications loaded from the database at a time
 * @param messagesPerSecond overall send rate; Telegram allows about 30 per second per bot
 * @param perChatInterval   minimum gap between two messages to the same chat; Telegram allows about 1 per second
 */
@ConfigurationProperties("telegram.delivery")
public record TelegramDeliveryProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("30s") Duration initialDelay,
        @DefaultValue("5m") Duration interval,
        @DefaultValue("100") int batchSize,
        @DefaultValue("25") int messagesPerSecond,
        @DefaultValue("1s") Duration perChatInterval) {

    public TelegramDeliveryProperties {
        if (batchSize <= 0 || messagesPerSecond <= 0) {
            throw new IllegalArgumentException("telegram.delivery.batch-size and messages-per-second must be positive");
        }
    }

    /** Minimum gap between any two messages, from {@link #messagesPerSecond}. */
    public Duration globalInterval() {
        return Duration.ofSeconds(1).dividedBy(messagesPerSecond);
    }
}
