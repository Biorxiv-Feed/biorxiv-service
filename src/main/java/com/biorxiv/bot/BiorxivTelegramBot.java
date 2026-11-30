package com.biorxiv.bot;

import com.biorxiv.config.TelegramBotProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.longpolling.BotSession;
import org.telegram.telegrambots.longpolling.interfaces.LongPollingUpdateConsumer;
import org.telegram.telegrambots.longpolling.starter.AfterBotRegistration;
import org.telegram.telegrambots.longpolling.starter.SpringLongPollingBot;
import org.telegram.telegrambots.longpolling.util.DefaultLongPollingUpdateConsumer;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

/**
 * The Telegram bot, receiving updates by long polling and handling them one at a time on its own thread
 * ({@link DefaultLongPollingUpdateConsumer}; Spring calls {@code close()} on shutdown).
 * For now it answers every message with {@link #REPLY};
 * commands (subscribe, daily limit) come later.
 */
@Slf4j
@Component
@ConditionalOnBooleanProperty("telegram.bot.enabled")
@RequiredArgsConstructor
public class BiorxivTelegramBot extends DefaultLongPollingUpdateConsumer implements SpringLongPollingBot {

    static final String REPLY = """
            Hi! bioRxiv Daily is still being built. Soon you'll be able to subscribe to bioRxiv categories \
            and get new preprints here every day.""";

    private final TelegramBotProperties properties;
    private final TelegramClient telegramClient;

    @Override
    public String getBotToken() {
        return properties.token();
    }

    @Override
    public LongPollingUpdateConsumer getUpdatesConsumer() {
        return this;
    }

    @Override
    public void consume(Update update) {
        if (!update.hasMessage()) {
            log.debug("Ignored update {} without a message", update.getUpdateId());
            return;
        }
        Long chatId = update.getMessage().getChatId();
        try {
            telegramClient.execute(SendMessage.builder().chatId(chatId).text(REPLY).build());
            log.info("Replied to chat {}", chatId);
        } catch (TelegramApiException e) {
            log.warn("Failed to reply to chat {}: {}", chatId, e.getMessage());
        }
    }

    @AfterBotRegistration
    public void afterRegistration(BotSession session) {
        log.info("Telegram bot @{} started long polling (running: {})", properties.username(), session.isRunning());
    }
}
