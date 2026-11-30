package com.biorxiv.bot;

import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.chat.Chat;
import org.telegram.telegrambots.meta.api.objects.message.Message;

/** Telegram updates as the bot receives them, for tests. In a private chat the chat id equals the user id. */
public final class BotUpdates {

    public static final long TELEGRAM_ID = 42L;
    public static final int KEYBOARD_MESSAGE_ID = 7;

    private BotUpdates() {
    }

    public static Message privateMessage(String text) {
        return message(new Chat(TELEGRAM_ID, "private"), text);
    }

    public static Message groupMessage(String text) {
        return message(new Chat(-100L, "group"), text);
    }

    public static CallbackQuery buttonTap(String data) {
        Message keyboard = message(new Chat(TELEGRAM_ID, "private"), "keyboard");
        keyboard.setMessageId(KEYBOARD_MESSAGE_ID);
        return new CallbackQuery("query-1", sender(), keyboard, null, data, null, "instance");
    }

    public static Update update(Message message) {
        Update update = new Update();
        update.setMessage(message);
        return update;
    }

    public static Update update(CallbackQuery query) {
        Update update = new Update();
        update.setCallbackQuery(query);
        return update;
    }

    private static Message message(Chat chat, String text) {
        Message message = new Message();
        message.setChat(chat);
        message.setFrom(sender());
        message.setText(text);
        return message;
    }

    private static User sender() {
        User user = new User(TELEGRAM_ID, "Jane", false);
        user.setUserName("jane");
        return user;
    }
}
