package com.biorxiv.bot;

import com.biorxiv.TestArticles;
import com.biorxiv.TestcontainersConfiguration;
import com.biorxiv.config.TelegramDeliveryProperties;
import com.biorxiv.entity.Notification;
import com.biorxiv.entity.NotificationStatus;
import com.biorxiv.entity.User;
import com.biorxiv.repository.NotificationRepository;
import com.biorxiv.service.ArticleService;
import com.biorxiv.service.NotificationService;
import com.biorxiv.service.ServiceTestConfiguration;
import com.biorxiv.service.UserService;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Real notification service and database; only Telegram is mocked, and the throttle never sleeps. */
@DataJpaTest
@Import({TestcontainersConfiguration.class, ServiceTestConfiguration.class})
class NotificationDelivererTests {

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private UserService userService;

    @Autowired
    private ArticleService articleService;

    @Autowired
    private NotificationRepository notificationRepository;

    private final TelegramSender sender = mock(TelegramSender.class);
    private User alice;
    private User bob;
    private int articleCounter;

    @BeforeEach
    void setUp() {
        alice = userService.registerOrUpdate(1L, "alice");
        bob = userService.registerOrUpdate(2L, "bob");
        when(sender.send(any(SendMessage.class), any(Long.class))).thenReturn(SendResult.SENT);
    }

    @Test
    void sendsUpToTheDailyLimitAndSkipsTheRest() {
        alice.setDailyArticleLimit(2);
        Notification first = pending(alice);
        Notification second = pending(alice);
        Notification overLimit = pending(alice);
        Notification forBob = pending(bob);
        User stopped = userService.registerOrUpdate(3L, null);
        Notification forStopped = pending(stopped);
        userService.deactivate(stopped.getId());

        NotificationDeliverer.DeliveryResult result = deliverer(100).deliverPending();

        assertThat(result).isEqualTo(new NotificationDeliverer.DeliveryResult(3, 0, 2, false));
        assertThat(statuses(first, second, overLimit, forBob, forStopped)).containsExactly(
                tuple(NotificationStatus.SENT, null),
                tuple(NotificationStatus.SENT, null),
                tuple(NotificationStatus.SKIPPED, NotificationDeliverer.DAILY_LIMIT_REACHED),
                tuple(NotificationStatus.SENT, null),
                tuple(NotificationStatus.SKIPPED, NotificationDeliverer.USER_INACTIVE));
        verify(sender, times(2)).send(any(SendMessage.class), eq(1L));
    }

    @Test
    void refusedMessagesCountAnAttemptAndBlockedUsersGetNothingMore() {
        Notification blocked = pending(alice);
        Notification afterBlock = pending(alice);
        Notification rejected = pending(bob);
        when(sender.send(any(SendMessage.class), eq(1L))).thenReturn(new SendResult.Blocked("403 Forbidden"));
        when(sender.send(any(SendMessage.class), eq(2L))).thenReturn(new SendResult.Rejected("400 Bad Request"));

        NotificationDeliverer.DeliveryResult result = deliverer(1).deliverPending();   // batch size 1: pages through

        assertThat(result).isEqualTo(new NotificationDeliverer.DeliveryResult(0, 2, 1, false));
        assertThat(statuses(blocked, afterBlock, rejected)).containsExactly(
                tuple(NotificationStatus.PENDING, "403 Forbidden"),
                tuple(NotificationStatus.SKIPPED, NotificationDeliverer.USER_INACTIVE),
                tuple(NotificationStatus.PENDING, "400 Bad Request"));
        assertThat(blocked.getAttempts()).isEqualTo(1);
        verify(sender, times(1)).send(any(SendMessage.class), eq(1L));   // not retried within the run
    }

    @Test
    void telegramTroubleStopsTheRunWithoutCountingAttempts() {
        Notification first = pending(alice);
        Notification second = pending(bob);
        when(sender.send(any(SendMessage.class), eq(1L)))
                .thenReturn(new SendResult.RateLimited("429 Too Many Requests", Duration.ofSeconds(5)));

        NotificationDeliverer.DeliveryResult result = deliverer(100).deliverPending();

        assertThat(result).isEqualTo(new NotificationDeliverer.DeliveryResult(0, 0, 0, true));
        assertThat(statuses(first, second)).containsOnly(tuple(NotificationStatus.PENDING, null));
        assertThat(first.getAttempts()).isZero();
        verify(sender, times(0)).send(any(SendMessage.class), eq(2L));
    }

    private NotificationDeliverer deliverer(int batchSize) {
        TelegramDeliveryProperties properties = new TelegramDeliveryProperties(
                true, Duration.ofSeconds(30), Duration.ofMinutes(5), batchSize, 25, Duration.ofSeconds(1));
        return new NotificationDeliverer(notificationService, sender, properties, System::nanoTime, duration -> {
        });
    }

    private Notification pending(User user) {
        return notificationRepository.save(Notification.builder()
                .user(user)
                .article(articleService.saveIfNew(TestArticles.article("10.1101/deliver." + (++articleCounter), 1)
                        .build()).orElseThrow())
                .build());
    }

    private static List<Tuple> statuses(Notification... notifications) {
        return Arrays.stream(notifications)
                .map(n -> tuple(n.getStatus(), n.getLastError()))
                .toList();
    }
}
