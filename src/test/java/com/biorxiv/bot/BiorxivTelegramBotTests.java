package com.biorxiv.bot;

import com.biorxiv.bot.command.CategoriesCommand;
import com.biorxiv.bot.command.LimitCommand;
import com.biorxiv.bot.command.MyCommand;
import com.biorxiv.bot.command.StartCommand;
import com.biorxiv.bot.command.StopCommand;
import com.biorxiv.config.TelegramBotProperties;
import com.biorxiv.entity.User;
import com.biorxiv.service.NotificationService;
import com.biorxiv.service.SubscriptionService;
import com.biorxiv.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.botapimethods.BotApiMethod;
import org.telegram.telegrambots.meta.api.methods.commands.SetMyCommands;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageReplyMarkup;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.commands.BotCommand;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import java.util.List;
import java.util.Optional;

import static com.biorxiv.bot.BotUpdates.TELEGRAM_ID;
import static com.biorxiv.bot.BotUpdates.buttonTap;
import static com.biorxiv.bot.BotUpdates.privateMessage;
import static com.biorxiv.bot.BotUpdates.update;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The whole bot wired as in the app: an update goes in, the Bot API calls it makes come out. */
class BiorxivTelegramBotTests {

    private final TelegramClient client = mock(TelegramClient.class);
    private final UserService userService = mock(UserService.class);
    private final SubscriptionService subscriptionService = mock(SubscriptionService.class);
    private final NotificationService notificationService = mock(NotificationService.class);
    private final CategoriesCommand categories = new CategoriesCommand(subscriptionService);
    private final BotCommandDispatcher dispatcher = new BotCommandDispatcher(List.of(
            new StartCommand(userService), categories, new MyCommand(subscriptionService),
            new LimitCommand(notificationService), new StopCommand(userService)), categories, userService);
    private final BiorxivTelegramBot bot = new BiorxivTelegramBot(
            new TelegramBotProperties(true, "123:test-token", "test_bot"), client, dispatcher,
            new TelegramSender(client, userService));

    private final User user = User.builder().id(3L).telegramId(TELEGRAM_ID).build();

    @BeforeEach
    void setUp() {
        when(userService.findByTelegramId(TELEGRAM_ID)).thenReturn(Optional.of(user));
        when(userService.registerOrUpdate(TELEGRAM_ID, "jane")).thenReturn(user);
    }

    @Test
    void repliesToACommand() throws TelegramApiException {
        bot.consume(update(privateMessage("/start")));

        ArgumentCaptor<SendMessage> sent = ArgumentCaptor.forClass(SendMessage.class);
        verify(client).execute(sent.capture());
        assertThat(sent.getValue().getChatId()).isEqualTo(String.valueOf(TELEGRAM_ID));
        assertThat(sent.getValue().getText()).startsWith("Welcome to bioRxiv Daily!");
    }

    @Test
    void answersAButtonTapAndRedrawsTheKeyboard() throws TelegramApiException {
        bot.consume(update(buttonTap("cat:GENOMICS")));

        ArgumentCaptor<BotApiMethod<?>> sent = ArgumentCaptor.captor();
        verify(client, times(2)).execute(sent.capture());
        assertThat(sent.getAllValues()).hasExactlyElementsOfTypes(AnswerCallbackQuery.class, EditMessageReplyMarkup.class);
        verify(subscriptionService).subscribe(3L, "genomics");
    }

    @Test
    void ignoresUpdatesWithoutMessageOrButton() {
        bot.consume(new Update());

        verifyNoInteractions(client);
    }

    @Test
    void failuresDoNotStopTheBot() throws TelegramApiException {
        when(client.execute(any(SendMessage.class))).thenThrow(new TelegramApiException("timeout"));
        assertThatCode(() -> bot.consume(update(privateMessage("/start")))).doesNotThrowAnyException();

        when(userService.findByTelegramId(TELEGRAM_ID)).thenThrow(new IllegalStateException("db down"));
        assertThatCode(() -> bot.consume(update(privateMessage("/my")))).doesNotThrowAnyException();
    }

    @Test
    void registersTheCommandMenu() throws TelegramApiException {
        bot.registerMenu();

        ArgumentCaptor<SetMyCommands> sent = ArgumentCaptor.forClass(SetMyCommands.class);
        verify(client).execute(sent.capture());
        assertThat(sent.getValue().getCommands()).extracting(BotCommand::getCommand)
                .containsExactly("start", "categories", "my", "limit", "stop", "help");
        assertThat(sent.getValue().getCommands()).extracting(BotCommand::getDescription)
                .allSatisfy(description -> assertThat(description).hasSizeBetween(3, 256));
    }

    @Test
    void failedMenuRegistrationDoesNotStopTheBot() throws TelegramApiException {
        when(client.execute(any(SetMyCommands.class))).thenThrow(new TelegramApiException("timeout"));

        assertThatCode(bot::registerMenu).doesNotThrowAnyException();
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
}
