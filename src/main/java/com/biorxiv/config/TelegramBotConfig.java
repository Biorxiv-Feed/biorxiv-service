package com.biorxiv.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.telegram.telegrambots.client.okhttp.OkHttpTelegramClient;
import org.telegram.telegrambots.meta.generics.TelegramClient;

/**
 * Client for calling the Telegram Bot API (sending messages). Receiving updates is the TelegramBots starter's job:
 * it registers every {@code SpringLongPollingBot} bean for long polling.
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
public class TelegramBotConfig {

    @Bean
    @ConditionalOnBooleanProperty("telegram.bot.enabled")
    TelegramClient telegramClient(TelegramBotProperties properties) {
        return new OkHttpTelegramClient(properties.token());
    }

    /** Without this line a run without the dev/prod profile looks like a bot that silently ignores messages. */
    @Bean
    @ConditionalOnBooleanProperty(name = "telegram.bot.enabled", havingValue = false, matchIfMissing = true)
    ApplicationListener<ApplicationReadyEvent> telegramBotDisabledNotice() {
        return event -> log.info("Telegram bot is off (telegram.bot.enabled=false); run with the dev or prod profile to start it");
    }
}
