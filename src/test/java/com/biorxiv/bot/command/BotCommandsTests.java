package com.biorxiv.bot.command;

import com.biorxiv.bot.CommandRequest;
import com.biorxiv.entity.Subscription;
import com.biorxiv.entity.User;
import com.biorxiv.service.NotificationService;
import com.biorxiv.service.SubscriptionService;
import com.biorxiv.service.UserService;
import com.biorxiv.util.BiorxivCategory;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.botapimethods.BotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageReplyMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;

import java.util.List;

import static com.biorxiv.bot.BotUpdates.KEYBOARD_MESSAGE_ID;
import static com.biorxiv.bot.BotUpdates.TELEGRAM_ID;
import static com.biorxiv.bot.BotUpdates.buttonTap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BotCommandsTests {

    private static final long USER_ID = 3L;

    private final UserService userService = mock(UserService.class);
    private final SubscriptionService subscriptionService = mock(SubscriptionService.class);
    private final NotificationService notificationService = mock(NotificationService.class);

    // --- /start

    @Test
    void startRegistersAndShowsWelcomeWithTheLimit() {
        User user = user(true);
        when(userService.registerOrUpdate(TELEGRAM_ID, "jane")).thenReturn(user);

        SendMessage reply = new StartCommand(userService).handle(request(user, ""));

        assertThat(reply.getText()).startsWith("Welcome to bioRxiv Daily!")
                .contains("up to " + User.DEFAULT_DAILY_ARTICLE_LIMIT + " new articles a day", "not affiliated with bioRxiv or CSHL");
    }

    @Test
    void startAfterStopWelcomesBack() {
        User stopped = user(false);
        when(userService.registerOrUpdate(TELEGRAM_ID, "jane")).thenReturn(user(true));

        SendMessage reply = new StartCommand(userService).handle(request(stopped, ""));

        assertThat(reply.getText()).isEqualTo(StartCommand.WELCOME_BACK);
    }

    // --- /categories

    @Test
    void categoriesShowsOneButtonPerSubscribableCategoryAndMarksFollowedOnes() {
        when(subscriptionService.getUserSubscriptions(USER_ID)).thenReturn(List.of(subscription("genomics")));

        SendMessage reply = new CategoriesCommand(subscriptionService).handle(request(user(true), ""));

        List<InlineKeyboardButton> buttons = buttons((InlineKeyboardMarkup) reply.getReplyMarkup());
        assertThat(reply.getText()).isEqualTo(CategoriesCommand.TEXT);
        assertThat(buttons).hasSize(BiorxivCategory.subscribable().size());
        assertThat(buttons).extracting(InlineKeyboardButton::getText)
                .contains("✅ Genomics", "Neuroscience", "Animal Behavior and Cognition")
                .doesNotContain("Epidemiology");
        assertThat(buttons).extracting(InlineKeyboardButton::getCallbackData)
                .contains("cat:GENOMICS")
                .allSatisfy(data -> assertThat(data.getBytes()).hasSizeLessThanOrEqualTo(64));
    }

    @Test
    void tappingACategoryFollowsItAndRedrawsTheKeyboard() {
        when(subscriptionService.getUserSubscriptions(USER_ID))
                .thenReturn(List.of())
                .thenReturn(List.of(subscription("neuroscience")));

        List<BotApiMethod<?>> calls = new CategoriesCommand(subscriptionService).onButton(user(true), buttonTap("cat:NEUROSCIENCE"));

        verify(subscriptionService).subscribe(USER_ID, "neuroscience");
        assertThat(calls).hasSize(2);
        assertThat(calls.get(0)).isInstanceOfSatisfying(AnswerCallbackQuery.class,
                answer -> assertThat(answer.getText()).isEqualTo("Following Neuroscience"));
        assertThat(calls.get(1)).isInstanceOfSatisfying(EditMessageReplyMarkup.class, edit -> {
            assertThat(edit.getChatId()).isEqualTo(String.valueOf(TELEGRAM_ID));
            assertThat(edit.getMessageId()).isEqualTo(KEYBOARD_MESSAGE_ID);
            assertThat(buttons(edit.getReplyMarkup())).extracting(InlineKeyboardButton::getText).contains("✅ Neuroscience");
        });
    }

    @Test
    void tappingAFollowedCategoryUnfollowsIt() {
        when(subscriptionService.getUserSubscriptions(USER_ID)).thenReturn(List.of(subscription("neuroscience")));

        List<BotApiMethod<?>> calls = new CategoriesCommand(subscriptionService).onButton(user(true), buttonTap("cat:NEUROSCIENCE"));

        verify(subscriptionService).unsubscribe(USER_ID, "neuroscience");
        assertThat(((AnswerCallbackQuery) calls.getFirst()).getText()).isEqualTo("Unfollowed Neuroscience");
    }

    @Test
    void outdatedOrUnsubscribableButtonChangesNothing() {
        CategoriesCommand command = new CategoriesCommand(subscriptionService);

        for (String data : List.of("cat:RENAMED", "cat:EPIDEMIOLOGY")) {
            assertThat(command.onButton(user(true), buttonTap(data)))
                    .singleElement()
                    .isInstanceOfSatisfying(AnswerCallbackQuery.class,
                            answer -> assertThat(answer.getText()).isEqualTo(CategoriesCommand.OUTDATED_BUTTON));
        }
        verify(subscriptionService, never()).subscribe(anyLong(), anyString());
    }

    // --- /my

    @Test
    void myListsCategoryLabelsAndLimit() {
        when(subscriptionService.getUserSubscriptions(USER_ID))
                .thenReturn(List.of(subscription("cell biology"), subscription("genomics")));

        String text = new MyCommand(subscriptionService).handle(request(user(true), "")).getText();

        assertThat(text).contains("You follow 2 categories:\n• Cell Biology\n• Genomics",
                        "Daily limit: " + User.DEFAULT_DAILY_ARTICLE_LIMIT + " articles")
                .doesNotContain(MyCommand.STOPPED);
    }

    @Test
    void myWithoutCategoriesAfterStop() {
        when(subscriptionService.getUserSubscriptions(USER_ID)).thenReturn(List.of());

        String text = new MyCommand(subscriptionService).handle(request(user(false), "")).getText();

        assertThat(text).startsWith(MyCommand.NO_CATEGORIES).endsWith(MyCommand.STOPPED);
    }

    // --- /limit

    @Test
    void limitShowsFullQuotaWhenNothingWasSentToday() {
        assertThat(limitReply(5, "")).isEqualTo("You can get up to 5 articles today.");
    }

    @Test
    void limitShowsWhatIsLeftToday() {
        assertThat(limitReply(3, "")).isEqualTo("You can get 3 more articles today (daily limit: 5).");
        assertThat(limitReply(1, "")).isEqualTo("You can get 1 more article today (daily limit: 5).");
    }

    @Test
    void limitSaysWhenTodaysLimitIsReached() {
        assertThat(limitReply(0, "")).isEqualTo("You've reached today's limit of 5 articles. More will come tomorrow.");
    }

    @Test
    void limitCannotBeChanged() {
        assertThat(limitReply(5, "10")).isEqualTo("You can get up to 5 articles today.\n\n" + LimitCommand.FIXED);
    }

    private String limitReply(int remaining, String args) {
        when(notificationService.remainingDailyQuota(USER_ID)).thenReturn(remaining);
        return new LimitCommand(notificationService).handle(request(user(true), args)).getText();
    }

    // --- /stop

    @Test
    void stopDeactivatesOnce() {
        assertThat(new StopCommand(userService).handle(request(user(true), "")).getText()).isEqualTo(StopCommand.STOPPED);
        verify(userService).deactivate(USER_ID);

        assertThat(new StopCommand(userService).handle(request(user(false), "")).getText())
                .isEqualTo(StopCommand.ALREADY_STOPPED);
    }

    // --- helpers

    private static User user(boolean active) {
        return User.builder().id(USER_ID).telegramId(TELEGRAM_ID).active(active).build();
    }

    private static CommandRequest request(User user, String args) {
        return new CommandRequest(user, TELEGRAM_ID, "jane", args);
    }

    private static Subscription subscription(String category) {
        return Subscription.builder().category(category).build();
    }

    private static List<InlineKeyboardButton> buttons(InlineKeyboardMarkup markup) {
        assertThat(markup.getKeyboard()).allSatisfy(row -> assertThat(row).hasSize(1));
        return markup.getKeyboard().stream().flatMap(InlineKeyboardRow::stream).toList();
    }
}

