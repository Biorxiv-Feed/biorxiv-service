package com.biorxiv.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.telegram.telegrambots.client.okhttp.OkHttpTelegramClient;
import org.telegram.telegrambots.meta.generics.TelegramClient;

/**
 * Client for calling the Telegram Bot API (sending messages). Receiving updates is the TelegramBots starter's job:
 * it registers every {@code SpringLongPollingBot} bean for long polling.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("telegram.bot.enabled")
public class TelegramBotConfig {

    @Bean
    TelegramClient telegramClient(TelegramBotProperties properties) {
        return new OkHttpTelegramClient(properties.token());
    }
}
