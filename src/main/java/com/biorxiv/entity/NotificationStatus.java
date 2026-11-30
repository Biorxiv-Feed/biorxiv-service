package com.biorxiv.entity;

/**
 * Delivery state of a {@link Notification}. Persisted by name ({@code EnumType.STRING}),
 * so constants must not be renamed without a data migration.
 */
public enum NotificationStatus {
    /** Waiting to be sent (or retried after a failed attempt). */
    PENDING,
    /** Delivered to the user's chat. */
    SENT,
    /** Gave up after {@code NotificationService.MAX_ATTEMPTS} failed attempts. */
    FAILED,
    /** Never sent and won't be: over the user's daily limit, or the user had stopped the bot. Reason in {@code last_error}. */
    SKIPPED
}
