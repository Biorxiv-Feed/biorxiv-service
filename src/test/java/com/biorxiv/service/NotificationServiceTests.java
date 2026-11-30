package com.biorxiv.service;

import com.biorxiv.TestArticles;
import com.biorxiv.TestcontainersConfiguration;
import com.biorxiv.entity.Article;
import com.biorxiv.entity.Notification;
import com.biorxiv.entity.NotificationStatus;
import com.biorxiv.entity.User;
import com.biorxiv.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;
import java.util.List;

import static com.biorxiv.service.ServiceTestConfiguration.NOW;
import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import({TestcontainersConfiguration.class, ServiceTestConfiguration.class})
class NotificationServiceTests {

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private UserService userService;

    @Autowired
    private SubscriptionService subscriptionService;

    @Autowired
    private ArticleService articleService;

    @Autowired
    private NotificationRepository notificationRepository;

    private User alice;
    private User bob;
    private int articleCounter;

    @BeforeEach
    void setUp() {
        alice = userService.registerOrUpdate(1L, "alice");
        bob = userService.registerOrUpdate(2L, "bob");
    }

    @Test
    void createForArticleNotifiesActiveSubscribersOnlyOnce() {
        User inactive = userService.registerOrUpdate(3L, null);
        subscriptionService.subscribe(alice.getId(), "genomics");
        subscriptionService.subscribe(bob.getId(), "neuroscience");
        subscriptionService.subscribe(inactive.getId(), "genomics");
        userService.deactivate(inactive.getId());
        Article article = newArticle("Genomics");

        assertThat(notificationService.createForArticle(article)).isEqualTo(1);
        assertThat(notificationService.createForArticle(article)).isZero();
        assertThat(notificationRepository.existsByUserIdAndArticleId(alice.getId(), article.getId())).isTrue();
        assertThat(notificationService.createForArticle(newArticle("zoology"))).isZero();   // no subscribers
    }

    @Test
    void createForArticleStopsAtTheDailyLimit() {
        alice.setDailyArticleLimit(2);
        subscriptionService.subscribe(alice.getId(), "genomics");
        subscriptionService.subscribe(bob.getId(), "genomics");
        sentAt(alice, NOW.minusDays(1));                       // yesterday: doesn't count
        sentAt(alice, NOW);                                    // sent today: counts
        notificationService.markSkipped(pending(alice).getId(), "daily limit reached");   // skipped: doesn't count

        assertThat(notificationService.createForArticle(newArticle("genomics"))).isEqualTo(2);   // alice now 2 of 2
        assertThat(notificationService.createForArticle(newArticle("genomics"))).isEqualTo(1);   // bob only

        assertThat(notificationService.findPendingBatch(0, 10))
                .extracting(n -> n.getUser().getId())
                .containsExactlyInAnyOrder(alice.getId(), bob.getId(), bob.getId());
    }

    @Test
    void createForNewPapersSkipsRevisionsAndWithdrawals() {
        subscriptionService.subscribe(alice.getId(), "genomics");
        Article paper = newArticle("genomics");
        Article revision = articleService.saveIfNew(TestArticles.article("10.1101/revised", 2).build()).orElseThrow();
        Article withdrawn = articleService.saveIfNew(TestArticles.article("10.1101/withdrawn", 1)
                .type("Withdrawn").build()).orElseThrow();

        assertThat(notificationService.createForNewPapers(List.of(paper, revision, withdrawn))).isEqualTo(1);
        assertThat(notificationRepository.existsByUserIdAndArticleId(alice.getId(), paper.getId())).isTrue();
    }

    @Test
    void findPendingBatchReturnsOnlyPendingUpToBatchSize() {
        Notification first = pending(alice);
        Notification second = pending(bob);
        Notification third = pending(alice);
        notificationService.markSent(first.getId());

        assertThat(notificationService.findPendingBatch(0, 1))
                .extracting(Notification::getId).containsExactly(second.getId());
        assertThat(notificationService.findPendingBatch(second.getId(), 5))
                .extracting(Notification::getId).containsExactly(third.getId());
    }

    @Test
    void markSkippedKeepsTheNotificationWithTheReason() {
        Notification notification = pending(alice);

        notificationService.markSkipped(notification.getId(), "daily limit reached");
        notificationService.markSent(notification.getId());   // ignored: no longer PENDING

        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.SKIPPED);
        assertThat(notification.getLastError()).isEqualTo("daily limit reached");
        assertThat(notification.getSentAt()).isNull();
        assertThat(notificationService.countSentToday(alice.getId())).isZero();
    }

    @Test
    void markSentRecordsSendTimeAndIgnoresRepeatedCalls() {
        Notification notification = pending(alice);

        notificationService.markSent(notification.getId());
        notificationService.markSent(notification.getId());   // ignored: already SENT

        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(notification.getSentAt()).isEqualTo(NOW);
        assertThat(notification.getAttempts()).isEqualTo(1);
    }

    @Test
    void markFailedRetriesUntilMaxAttemptsThenFails() {
        Notification notification = pending(alice);

        for (int attempt = 1; attempt < NotificationService.MAX_ATTEMPTS; attempt++) {
            notificationService.markFailed(notification.getId(), "timeout " + attempt);
            assertThat(notification.getStatus()).isEqualTo(NotificationStatus.PENDING);
        }
        notificationService.markFailed(notification.getId(), "blocked by user");

        assertThat(notification.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(notification.getAttempts()).isEqualTo(NotificationService.MAX_ATTEMPTS);
        assertThat(notification.getLastError()).isEqualTo("blocked by user");
        assertThat(notification.getSentAt()).isNull();
    }

    @Test
    void remainingDailyQuotaCountsOnlyTodaysSentNotifications() {
        userService.getById(alice.getId()).setDailyArticleLimit(2);   // per-user value, e.g. changed in the DB
        sentAt(alice, NOW.minusDays(1));                       // yesterday: not counted
        notificationService.markSent(pending(alice).getId());  // today
        sentAt(bob, NOW);                                      // other user

        assertThat(notificationService.countSentToday(alice.getId())).isEqualTo(1);
        assertThat(notificationService.remainingDailyQuota(alice.getId())).isEqualTo(1);

        notificationService.markSent(pending(alice).getId());
        notificationService.markSent(pending(alice).getId());  // over the limit

        assertThat(notificationService.remainingDailyQuota(alice.getId())).isZero();
    }

    private Notification pending(User user) {
        return notificationRepository.save(Notification.builder().user(user).article(newArticle("genomics")).build());
    }

    private void sentAt(User user, LocalDateTime sentAt) {
        notificationRepository.save(Notification.builder()
                .user(user)
                .article(newArticle("genomics"))
                .status(NotificationStatus.SENT)
                .sentAt(sentAt)
                .build());
    }

    private Article newArticle(String category) {
        return articleService.saveIfNew(TestArticles.article("10.1101/test." + (++articleCounter), 1)
                .category(category)
                .build()).orElseThrow();
    }
}
