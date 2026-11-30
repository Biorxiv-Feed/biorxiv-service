package com.biorxiv.bot;

import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

/**
 * One bot command. {@link BotCommandDispatcher} collects every handler bean, routes {@code /<name>} to it and lists
 * it in the Telegram command menu and {@code /help}, in {@link org.springframework.core.annotation.Order} order.
 * Handlers return the reply instead of sending it, so they need no Telegram connection.
 */
public interface CommandHandler {

    /** Command without the slash, lower case, as typed by the user (e.g. {@code "limit"}). */
    String name();

    /** One line for the Telegram menu and {@code /help} (Telegram allows 3–256 characters). */
    String description();

    SendMessage handle(CommandRequest request);
}
