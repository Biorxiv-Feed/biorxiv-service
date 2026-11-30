package com.biorxiv.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code telegram.bot.*} settings. The bot is off by default; the {@code dev} and {@code prod} profiles switch it on
 * with their own bot's token and username (see {@code docs/telegram-bots.md}).
 *
 * @param enabled  whether the bot connects to Telegram (long polling); also drives the starter's
 *                 {@code telegrambots.enabled}
 * @param token    bot token from BotFather; required when enabled
 * @param username bot username without {@code @}, used in logs
 */
@ConfigurationProperties("telegram.bot")
public record TelegramBotProperties(boolean enabled, String token, String username) {

    public TelegramBotProperties {
        if (enabled && (token == null || token.isBlank())) {
            throw new IllegalArgumentException("telegram.bot.token must be set when telegram.bot.enabled=true");
        }
    }

    /** Keeps the token out of logs and error messages. */
    @Override
    public String toString() {
        return "TelegramBotProperties[enabled=" + enabled + ", username=" + username + "]";
    }
}
