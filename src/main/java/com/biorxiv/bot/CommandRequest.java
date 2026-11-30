package com.biorxiv.bot;

import com.biorxiv.entity.User;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;

/**
 * A command sent in a private chat.
 *
 * @param user     the sender, registered on first contact (may be inactive after {@code /stop})
 * @param chatId   the private chat to reply to
 * @param username the sender's Telegram username, or {@code null}
 * @param args     text after the command, trimmed; empty if none
 */
public record CommandRequest(User user, Long chatId, String username, String args) {

    public SendMessage reply(String text) {
        return SendMessage.builder().chatId(chatId).text(text).build();
    }

    public SendMessage reply(String text, InlineKeyboardMarkup keyboard) {
        return SendMessage.builder().chatId(chatId).text(text).replyMarkup(keyboard).build();
    }
}
