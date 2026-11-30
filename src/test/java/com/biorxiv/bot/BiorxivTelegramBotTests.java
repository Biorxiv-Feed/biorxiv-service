package com.biorxiv.bot;

import com.biorxiv.config.TelegramBotProperties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.chat.Chat;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BiorxivTelegramBotTests {

    private final TelegramClient client = mock(TelegramClient.class);
    private final BiorxivTelegramBot bot =
            new BiorxivTelegramBot(new TelegramBotProperties(true, "123:test-token", "test_bot"), client);

    @Test
    void repliesToAnyMessage() throws TelegramApiException {
        bot.consume(messageFromChat(42L));

        ArgumentCaptor<SendMessage> sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(client).execute(sent.capture());
        assertThat(sent.getValue().getChatId()).isEqualTo("42");
        assertThat(sent.getValue().getText()).isEqualTo(BiorxivTelegramBot.REPLY);
    }

    @Test
    void ignoresUpdatesWithoutMessage() {
        bot.consume(new Update());

        verifyNoInteractions(client);
    }

    @Test
    void failedReplyDoesNotStopTheBot() throws TelegramApiException {
        when(client.execute(any(SendMessage.class))).thenThrow(new TelegramApiException("Forbidden: bot was blocked"));

        assertThatCode(() -> bot.consume(messageFromChat(42L))).doesNotThrowAnyException();
    }

    @Test
    void enabledBotNeedsToken() {
        assertThatThrownBy(() -> new TelegramBotProperties(true, " ", "test_bot"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatCode(() -> new TelegramBotProperties(false, null, null)).doesNotThrowAnyException();
    }

    @Test
    void propertiesToStringHidesToken() {
        assertThat(new TelegramBotProperties(true, "123:test-token", "test_bot").toString())
                .doesNotContain("test-token");
    }

    @Test
    void previewKeepsLogToOneShortLine() {
        assertThat(BiorxivTelegramBot.preview("hi\nthere\r\n\r\nbot")).isEqualTo("hi there bot");
        assertThat(BiorxivTelegramBot.preview("x".repeat(150))).isEqualTo("x".repeat(100) + "…");
        assertThat(BiorxivTelegramBot.preview(null)).isEqualTo("<no text>");
    }

    private static Update messageFromChat(long chatId) {
        Message message = new Message();
        message.setChat(new Chat(chatId, "private"));
        message.setText("hello");
        Update update = new Update();
        update.setMessage(message);
        return update;
    }
}
