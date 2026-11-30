package com.biorxiv.bot;

import com.biorxiv.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.botapimethods.BotApiMethod;
import org.telegram.telegrambots.meta.api.objects.ResponseParameters;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.time.Duration;

/**
 * Sends Bot API calls addressed to one user's private chat. Failures are logged and returned as a {@link SendResult},
 * never thrown. If Telegram answers 403 (the user blocked the bot or deleted their account), the user is deactivated,
 * so nothing more is sent until they press /start again.
 */
@Slf4j
@Component
@ConditionalOnBooleanProperty("telegram.bot.enabled")
@RequiredArgsConstructor
public class TelegramSender {

    static final int FORBIDDEN = 403;
    static final int TOO_MANY_REQUESTS = 429;

    private final TelegramClient telegramClient;
    private final UserService userService;

    public SendResult send(BotApiMethod<?> method, long telegramId) {
        try {
            telegramClient.execute(method);
            return SendResult.SENT;
        } catch (TelegramApiRequestException e) {
            return onApiError(method, telegramId, e);
        } catch (TelegramApiException e) {
            log.warn("Failed to send {} to telegramId={}: {}", method.getMethod(), telegramId, e.getMessage());
            return new SendResult.Unavailable(e.getMessage());
        }
    }

    private SendResult onApiError(BotApiMethod<?> method, long telegramId, TelegramApiRequestException e) {
        int code = e.getErrorCode() == null ? 0 : e.getErrorCode();
        String error = code + " " + e.getApiResponse();
        if (code == FORBIDDEN) {
            deactivateBlocked(telegramId, e);
            return new SendResult.Blocked(error);
        }
        log.warn("Telegram rejected {} to telegramId={}: {}", method.getMethod(), telegramId, error);
        if (code == TOO_MANY_REQUESTS) {
            return new SendResult.RateLimited(error, retryAfter(e.getParameters()));
        }
        if (code == 0 || code >= 500) {
            return new SendResult.Unavailable(error);
        }
        return new SendResult.Rejected(error);
    }

    private static Duration retryAfter(ResponseParameters parameters) {
        return parameters == null || parameters.getRetryAfter() == null
                ? null
                : Duration.ofSeconds(parameters.getRetryAfter());
    }

    private void deactivateBlocked(long telegramId, TelegramApiRequestException e) {
        userService.findByTelegramId(telegramId).ifPresentOrElse(
                user -> {
                    log.warn("User id={} can't be reached ({}): deactivating", user.getId(), e.getApiResponse());
                    userService.deactivate(user.getId());
                },
                () -> log.warn("Unknown telegramId={} can't be reached ({})", telegramId, e.getApiResponse()));
    }
}
