package com.biorxiv.bot;

import com.biorxiv.entity.User;
import com.biorxiv.service.UserService;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.ApiResponse;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.util.Optional;

import static com.biorxiv.bot.BotUpdates.TELEGRAM_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TelegramSenderTests {

    private final TelegramClient client = mock(TelegramClient.class);
    private final UserService userService = mock(UserService.class);
    private final TelegramSender sender = new TelegramSender(client, userService);
    private final SendMessage message = SendMessage.builder().chatId(TELEGRAM_ID).text("hi").build();

    @Test
    void sendsTheCall() throws TelegramApiException {
        assertThat(sender.send(message, TELEGRAM_ID)).isTrue();

        verify(client).execute(message);
    }

    @Test
    void blockedBotDeactivatesTheUser() throws TelegramApiException {
        when(client.execute(any(SendMessage.class))).thenThrow(apiError(403, "Forbidden: bot was blocked by the user"));
        when(userService.findByTelegramId(TELEGRAM_ID))
                .thenReturn(Optional.of(User.builder().id(3L).telegramId(TELEGRAM_ID).build()));

        assertThat(sender.send(message, TELEGRAM_ID)).isFalse();

        verify(userService).deactivate(3L);
    }

    @Test
    void otherFailuresKeepTheUserActive() throws TelegramApiException {
        when(client.execute(any(SendMessage.class)))
                .thenThrow(apiError(400, "Bad Request: message is too long"))
                .thenThrow(new TelegramApiException("connection reset"));

        assertThat(sender.send(message, TELEGRAM_ID)).isFalse();
        assertThat(sender.send(message, TELEGRAM_ID)).isFalse();

        verify(userService, never()).deactivate(anyLong());
    }

    private static TelegramApiRequestException apiError(int code, String description) {
        return new TelegramApiRequestException("Error sending message",
                new ApiResponse<>(false, code, description, null, null));
    }
}
