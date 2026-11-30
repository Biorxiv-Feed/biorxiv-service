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
import org.telegram.telegrambots.meta.api.methods.commands.SetMyCommands;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.commands.BotCommand;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.util.List;

/**
 * The Telegram bot, receiving updates by long polling and handling them one at a time on its own thread
 * ({@link DefaultLongPollingUpdateConsumer}; Spring calls {@code close()} on shutdown).
 * Messages and button taps go to {@link BotCommandDispatcher}; replies go out through {@link TelegramSender}.
 * On start it registers the command menu with Telegram (setMyCommands).
 */
@Slf4j
@Component
@ConditionalOnBooleanProperty("telegram.bot.enabled")
@RequiredArgsConstructor
public class BiorxivTelegramBot extends DefaultLongPollingUpdateConsumer implements SpringLongPollingBot {

    private static final int PREVIEW_LENGTH = 100;

    private final TelegramBotProperties properties;
    private final TelegramClient telegramClient;
    private final BotCommandDispatcher dispatcher;
    private final TelegramSender sender;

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
        try {
            if (update.hasMessage()) {
                onMessage(update.getMessage());
            } else if (update.hasCallbackQuery()) {
                onButton(update.getCallbackQuery());
            } else {
                log.debug("Ignored update {} without a message or button tap", update.getUpdateId());
            }
        } catch (RuntimeException e) {
            // e.g. the database is down; the next update gets a fresh try
            log.error("Failed to handle update {}", update.getUpdateId(), e);
        }
    }

    private void onMessage(Message message) {
        // Message content is private: DEBUG only (switched on in the dev profile), never at INFO.
        log.debug("Message from chat [{}]: [{}]", message.getChatId(), preview(message.getText()));
        dispatcher.onMessage(message).ifPresent(reply -> sender.send(reply, message.getFrom().getId()));
    }

    private void onButton(CallbackQuery query) {
        log.debug("Button [{}] from telegramId={}", preview(query.getData()), query.getFrom().getId());
        dispatcher.onButton(query).forEach(call -> sender.send(call, query.getFrom().getId()));
    }

    /** One log line per message: line breaks flattened, cut to {@value #PREVIEW_LENGTH} characters. */
    static String preview(String text) {
        if (text == null) {
            return "<no text>";
        }
        String oneLine = text.replaceAll("\\R+", " ");
        return oneLine.length() <= PREVIEW_LENGTH ? oneLine : oneLine.substring(0, PREVIEW_LENGTH) + "…";
    }

    @AfterBotRegistration
    public void afterRegistration(BotSession session) {
        log.info("Telegram bot @{} started long polling (running: {})", properties.username(), session.isRunning());
        registerMenu();
    }

    /** The menu Telegram shows next to the input field. A failure only costs the menu, so the bot keeps running. */
    void registerMenu() {
        List<BotCommand> commands = dispatcher.menu();
        try {
            telegramClient.execute(SetMyCommands.builder().commands(commands).build());
            log.info("Registered {} bot commands in the Telegram menu: {}", commands.size(),
                    commands.stream().map(command -> "/" + command.getCommand()).toList());
        } catch (TelegramApiException e) {
            log.warn("Failed to register the bot command menu: {}", e.getMessage());
        }
    }
}
