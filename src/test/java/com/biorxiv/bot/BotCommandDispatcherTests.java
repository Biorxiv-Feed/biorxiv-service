package com.biorxiv.bot;

import com.biorxiv.bot.command.CategoriesCommand;
import com.biorxiv.entity.User;
import com.biorxiv.service.SubscriptionService;
import com.biorxiv.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.commands.BotCommand;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.biorxiv.bot.BotUpdates.TELEGRAM_ID;
import static com.biorxiv.bot.BotUpdates.buttonTap;
import static com.biorxiv.bot.BotUpdates.groupMessage;
import static com.biorxiv.bot.BotUpdates.privateMessage;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class BotCommandDispatcherTests {

    private final UserService userService = mock(UserService.class);
    private final SubscriptionService subscriptionService = mock(SubscriptionService.class);
    private final CategoriesCommand categories = new CategoriesCommand(subscriptionService);
    private final RecordingHandler echo = new RecordingHandler("echo");
    private final BotCommandDispatcher dispatcher =
            new BotCommandDispatcher(List.of(echo, categories), categories, userService);

    private final User user = User.builder().id(3L).telegramId(TELEGRAM_ID).build();

    @BeforeEach
    void setUp() {
        when(userService.findByTelegramId(TELEGRAM_ID)).thenReturn(Optional.of(user));
    }

    @Test
    void routesCommandWithArgumentsToItsHandler() {
        SendMessage reply = dispatcher.onMessage(privateMessage("  /echo   hello  world ")).orElseThrow();

        assertThat(reply.getText()).isEqualTo("echo: hello  world");
        assertThat(reply.getChatId()).isEqualTo(String.valueOf(TELEGRAM_ID));
        assertThat(echo.requests).singleElement().satisfies(request -> {
            assertThat(request.user()).isSameAs(user);
            assertThat(request.username()).isEqualTo("jane");
        });
    }

    @Test
    void commandNameIgnoresCaseAndBotUsernameSuffix() {
        dispatcher.onMessage(privateMessage("/ECHO@biorxiv_daily_bot 1"));

        assertThat(echo.requests).extracting(CommandRequest::args).containsExactly("1");
    }

    @Test
    void registersUnknownSenderBeforeHandlingTheCommand() {
        User registered = User.builder().id(9L).telegramId(TELEGRAM_ID).build();
        when(userService.findByTelegramId(TELEGRAM_ID)).thenReturn(Optional.empty());
        when(userService.registerOrUpdate(TELEGRAM_ID, "jane")).thenReturn(registered);

        dispatcher.onMessage(privateMessage("/echo"));

        assertThat(echo.requests).singleElement().extracting(CommandRequest::user).isSameAs(registered);
    }

    @Test
    void unknownCommandAndPlainTextGetAHint() {
        assertThat(dispatcher.onMessage(privateMessage("/nope")).orElseThrow().getText())
                .isEqualTo(BotCommandDispatcher.UNKNOWN_COMMAND);
        assertThat(dispatcher.onMessage(privateMessage("hello")).orElseThrow().getText())
                .isEqualTo(BotCommandDispatcher.NOT_A_COMMAND);
        assertThat(dispatcher.onMessage(privateMessage(null)).orElseThrow().getText())   // e.g. a sticker
                .isEqualTo(BotCommandDispatcher.NOT_A_COMMAND);
        verifyNoInteractions(userService);
    }

    @Test
    void ignoresGroupChats() {
        assertThat(dispatcher.onMessage(groupMessage("/echo"))).isEmpty();
        assertThat(echo.requests).isEmpty();
    }

    @Test
    void failingHandlerGetsAnApology() {
        echo.failure = new IllegalStateException("boom");

        assertThat(dispatcher.onMessage(privateMessage("/echo")).orElseThrow().getText())
                .isEqualTo(BotCommandDispatcher.FAILED);
    }

    @Test
    void helpAndMenuListTheSameCommandsInOrder() {
        assertThat(dispatcher.menu()).extracting(BotCommand::getCommand).containsExactly("echo", "categories", "help");

        String help = dispatcher.onMessage(privateMessage("/help")).orElseThrow().getText();
        assertThat(help).contains("/echo – Echoes", "/categories – Choose categories to follow", "/help – Show all commands");
        verify(userService, never()).registerOrUpdate(TELEGRAM_ID, "jane");
    }

    @Test
    void rejectsDuplicateOrInvalidCommandNames() {
        assertThatThrownBy(() -> new BotCommandDispatcher(List.of(echo, new RecordingHandler("echo")), categories, userService))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new BotCommandDispatcher(List.of(new RecordingHandler("Echo")), categories, userService))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new BotCommandDispatcher(List.of(new RecordingHandler("help")), categories, userService))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void unknownButtonIsAnsweredAsOutdated() {
        assertThat(dispatcher.onButton(buttonTap("something-else")))
                .singleElement()
                .isInstanceOfSatisfying(AnswerCallbackQuery.class,
                        answer -> assertThat(answer.getText()).isEqualTo(CategoriesCommand.OUTDATED_BUTTON));
    }

    @Test
    void failingButtonIsAnsweredWithAnApology() {
        when(subscriptionService.getUserSubscriptions(user.getId())).thenThrow(new IllegalStateException("db down"));

        assertThat(dispatcher.onButton(buttonTap("cat:GENOMICS")))
                .singleElement()
                .isInstanceOfSatisfying(AnswerCallbackQuery.class,
                        answer -> assertThat(answer.getText()).isEqualTo(BotCommandDispatcher.FAILED));
    }

    private static final class RecordingHandler implements CommandHandler {

        private final String name;
        private final List<CommandRequest> requests = new ArrayList<>();
        private RuntimeException failure;

        private RecordingHandler(String name) {
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String description() {
            return "Echoes";
        }

        @Override
        public SendMessage handle(CommandRequest request) {
            requests.add(request);
            if (failure != null) {
                throw failure;
            }
            return request.reply("echo: " + request.args());
        }
    }
}
