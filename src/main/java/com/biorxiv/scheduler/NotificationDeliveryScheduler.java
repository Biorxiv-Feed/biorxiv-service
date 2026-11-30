package com.biorxiv.scheduler;

import com.biorxiv.bot.NotificationDeliverer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends pending notifications every {@code telegram.delivery.interval}, counted from the end of the previous run.
 * Runs only while the bot is on; disable with {@code telegram.delivery.enabled=false}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBooleanProperty(name = {"telegram.bot.enabled", "telegram.delivery.enabled"})
public class NotificationDeliveryScheduler {

    private final NotificationDeliverer deliverer;

    @Scheduled(initialDelayString = "${telegram.delivery.initial-delay}", fixedDelayString = "${telegram.delivery.interval}")
    public void deliver() {
        try {
            deliverer.deliverPending();
        } catch (RuntimeException e) {
            // e.g. the database is down; notifications stay PENDING and the next run tries again
            log.error("Notification delivery failed", e);
        }
    }
}
