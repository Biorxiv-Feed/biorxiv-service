package com.biorxiv.bot;

import com.biorxiv.config.TelegramDeliveryProperties;
import com.biorxiv.entity.Notification;
import com.biorxiv.entity.User;
import com.biorxiv.service.NotificationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Sends {@code PENDING} notifications to the users' chats, oldest first, one pass over the queue per run.
 * <ul>
 *   <li>Daily limit: a user gets at most their remaining quota for today; the rest are marked {@code SKIPPED}
 *       (kept in the database, never sent). Notifications of inactive users are skipped as well.</li>
 *   <li>Rate limits: {@link SendThrottle} spaces messages overall and per chat.</li>
 *   <li>Failures: a refused message (403, other 4xx) counts as a failed attempt and is retried on a later run, up to
 *       {@link NotificationService#MAX_ATTEMPTS}. A 429, a 5xx or a network error stops the run without counting an
 *       attempt: the message is fine, Telegram is not, and the next run tries again.</li>
 * </ul>
 * Not transactional, like the fetch: each status update commits on its own, and no transaction stays open while
 * waiting for Telegram.
 */
@Slf4j
@Component
@ConditionalOnBooleanProperty("telegram.bot.enabled")
public class NotificationDeliverer {

    static final String DAILY_LIMIT_REACHED = "daily limit reached";
    static final String USER_INACTIVE = "user inactive";

    private final NotificationService notificationService;
    private final TelegramSender sender;
    private final TelegramDeliveryProperties properties;
    private final LongSupplier nanoTime;
    private final SendThrottle.Sleeper sleeper;

    @Autowired
    public NotificationDeliverer(NotificationService notificationService, TelegramSender sender,
                                 TelegramDeliveryProperties properties) {
        this(notificationService, sender, properties, System::nanoTime, SendThrottle.THREAD_SLEEP);
    }

    NotificationDeliverer(NotificationService notificationService, TelegramSender sender,
                          TelegramDeliveryProperties properties, LongSupplier nanoTime, SendThrottle.Sleeper sleeper) {
        this.notificationService = notificationService;
        this.sender = sender;
        this.properties = properties;
        this.nanoTime = nanoTime;
        this.sleeper = sleeper;
    }

    /** Counts of one run; {@code stopped} if Telegram was unavailable or rate limited, leaving the rest for later. */
    public record DeliveryResult(int sent, int failed, int skipped, boolean stopped) {
    }

    public DeliveryResult deliverPending() {
        Run run = new Run(new SendThrottle(properties.globalInterval(), properties.perChatInterval(), nanoTime, sleeper));
        long afterId = 0;
        try {
            List<Notification> batch;
            do {
                batch = notificationService.findPendingBatch(afterId, properties.batchSize());
                for (Notification notification : batch) {
                    afterId = notification.getId();
                    if (!run.deliver(notification)) {
                        return run.finish(true);
                    }
                }
            } while (batch.size() == properties.batchSize());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();   // shutting down; the rest stays PENDING for the next start
            log.info("Notification delivery interrupted");
            return run.finish(true);
        }
        return run.finish(false);
    }

    /** State of one delivery run. */
    private class Run {

        private final SendThrottle throttle;
        /** Articles each user may still get today, looked up once per run and counted down locally. */
        private final Map<Long, Integer> remainingQuota = new HashMap<>();
        /** Users who blocked the bot during this run (their loaded entities still say active). */
        private final Set<Long> blockedUsers = new HashSet<>();
        private int sent;
        private int failed;
        private int skipped;

        Run(SendThrottle throttle) {
            this.throttle = throttle;
        }

        /** @return {@code false} if the run must stop (Telegram unavailable or rate limited) */
        boolean deliver(Notification notification) throws InterruptedException {
            User user = notification.getUser();
            if (!user.getActive() || blockedUsers.contains(user.getId())) {
                skip(notification, USER_INACTIVE);
                return true;
            }
            int quota = remainingQuota.computeIfAbsent(user.getId(), notificationService::remainingDailyQuota);
            if (quota <= 0) {
                skip(notification, DAILY_LIMIT_REACHED);
                return true;
            }

            throttle.awaitTurn(user.getTelegramId());
            SendResult result = sender.send(NotificationMessages.of(notification), user.getTelegramId());
            switch (result) {
                case SendResult.Sent ignored -> {
                    notificationService.markSent(notification.getId());
                    remainingQuota.put(user.getId(), quota - 1);
                    sent++;
                }
                case SendResult.Blocked blocked -> {
                    blockedUsers.add(user.getId());
                    fail(notification, blocked.error());
                }
                case SendResult.Rejected rejected -> fail(notification, rejected.error());
                case SendResult.RateLimited limited -> {
                    log.warn("Telegram rate limit hit (retry after {}); stopping notification delivery until the next run",
                            limited.retryAfter());
                    return false;
                }
                case SendResult.Unavailable unavailable -> {
                    log.warn("Telegram unavailable ({}); stopping notification delivery until the next run",
                            unavailable.error());
                    return false;
                }
            }
            return true;
        }

        private void skip(Notification notification, String reason) {
            notificationService.markSkipped(notification.getId(), reason);
            skipped++;
        }

        private void fail(Notification notification, String error) {
            notificationService.markFailed(notification.getId(), error);
            failed++;
        }

        DeliveryResult finish(boolean stopped) {
            DeliveryResult result = new DeliveryResult(sent, failed, skipped, stopped);
            if (sent + failed + skipped > 0 || stopped) {
                log.info("Notification delivery {}: {} sent, {} failed, {} skipped",
                        stopped ? "stopped early" : "done", sent, failed, skipped);
            } else {
                log.debug("Notification delivery: nothing pending");
            }
            return result;
        }
    }
}
