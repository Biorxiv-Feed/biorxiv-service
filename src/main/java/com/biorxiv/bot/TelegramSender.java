package com.biorxiv.bot;

import com.biorxiv.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.botapimethods.BotApiMethod;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

/**
 * Sends Bot API calls addressed to one user's private chat. Failures are logged, never thrown.
 * If Telegram answers 403 (the user blocked the bot or deleted their account), the user is deactivated,
 * so nothing more is sent until they press /start again.
 */
@Slf4j
@Component
@ConditionalOnBooleanProperty("telegram.bot.enabled")
@RequiredArgsConstructor
public class TelegramSender {

    static final int FORBIDDEN = 403;

    private final TelegramClient telegramClient;
    private final UserService userService;

    /** @return {@code true} if Telegram accepted the call */
    public boolean send(BotApiMethod<?> method, long telegramId) {
        try {
            telegramClient.execute(method);
            return true;
        } catch (TelegramApiRequestException e) {
            if (Integer.valueOf(FORBIDDEN).equals(e.getErrorCode())) {
                deactivateBlocked(telegramId, e);
            } else {
                log.warn("Telegram rejected {} to telegramId={}: {} {}",
                        method.getMethod(), telegramId, e.getErrorCode(), e.getApiResponse());
            }
        } catch (TelegramApiException e) {
            log.warn("Failed to send {} to telegramId={}: {}", method.getMethod(), telegramId, e.getMessage());
        }
        return false;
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
