package com.biorxiv.service;

import com.biorxiv.entity.Article;
import com.biorxiv.entity.Notification;

import java.util.Collection;
import java.util.List;

public interface NotificationService {

    /** A failed notification is retried until it has been attempted this many times. */
    int MAX_ATTEMPTS = 3;

    /**
     * Creates a {@code PENDING} notification for every active subscriber of the article's
     * category who has not been notified about this article yet and still has room under their daily limit
     * (sent today plus still pending is below {@code dailyArticleLimit}). Users at their limit get no notification;
     * the article is stored all the same.
     *
     * @return the number of notifications created
     */
    int createForArticle(Article article);

    /**
     * Runs {@link #createForArticle} for each article that is a new paper: version 1 and not a withdrawal notice
     * ({@code type} "withdrawn"). Revisions and withdrawals are skipped, so subscribers hear about a paper once.
     *
     * @return the number of notifications created
     */
    int createForNewPapers(Collection<Article> articles);

    /**
     * Up to {@code batchSize} {@code PENDING} notifications with an id above {@code afterId}, lowest id first,
     * with user and article loaded. Pass the last id of the previous batch to get the next one (0 to start).
     */
    List<Notification> findPendingBatch(long afterId, int batchSize);

    /** Marks a {@code PENDING} notification as {@code SENT} and records the send time. */
    void markSent(Long notificationId);

    /**
     * Marks a {@code PENDING} notification as {@code SKIPPED}: it stays stored but is never sent.
     * The reason (e.g. daily limit reached) goes to {@code lastError}.
     */
    void markSkipped(Long notificationId, String reason);

    /**
     * Records a failed delivery attempt. The notification stays {@code PENDING} for a retry
     * until {@link #MAX_ATTEMPTS} is reached, then becomes {@code FAILED}.
     */
    void markFailed(Long notificationId, String error);

    /** Notifications sent to the user since the start of today. */
    long countSentToday(Long userId);

    /** How many more articles the user may receive today ({@code dailyArticleLimit} minus sent today, never negative). */
    int remainingDailyQuota(Long userId);
}
