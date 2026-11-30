package com.biorxiv.bot.command;

import com.biorxiv.bot.CommandHandler;
import com.biorxiv.bot.CommandRequest;
import com.biorxiv.entity.Subscription;
import com.biorxiv.entity.User;
import com.biorxiv.service.SubscriptionService;
import com.biorxiv.util.BiorxivCategory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.botapimethods.BotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageReplyMarkup;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.message.MaybeInaccessibleMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Shows one button per {@link BiorxivCategory#subscribable()} category, one per row (two per row would cut off
 * long labels). A ✅ marks the ones the user follows; tapping a button toggles that subscription and redraws
 * the keyboard in place.
 */
@Slf4j
@Component
@Order(2)
@RequiredArgsConstructor
public class CategoriesCommand implements CommandHandler {

    /** Button data is {@code cat:<enum constant>}; Telegram allows up to 64 bytes. */
    public static final String BUTTON_PREFIX = "cat:";

    static final String TEXT = "Tap a category to follow or unfollow it. ✅ marks the ones you follow.";
    public static final String OUTDATED_BUTTON = "This button is out of date. Send /categories again.";
    static final String FOLLOWING = "✅ ";

    private final SubscriptionService subscriptionService;

    @Override
    public String name() {
        return "categories";
    }

    @Override
    public String description() {
        return "Choose categories to follow";
    }

    @Override
    public SendMessage handle(CommandRequest request) {
        return request.reply(TEXT, keyboard(followed(request.user())));
    }

    /**
     * Toggles the tapped category. Returns the answer to the tap (a short toast; Telegram shows a spinner until it
     * arrives) and, if the subscription changed, the redrawn keyboard.
     */
    public List<BotApiMethod<?>> onButton(User user, CallbackQuery query) {
        Optional<BiorxivCategory> tapped = parse(query.getData()).filter(BiorxivCategory::acceptsNewPreprints);
        if (tapped.isEmpty()) {
            log.warn("User id={} tapped an unknown category button", user.getId());
            return List.of(answer(query, OUTDATED_BUTTON));
        }
        BiorxivCategory category = tapped.get();
        String toast;
        if (followed(user).contains(category.value())) {
            subscriptionService.unsubscribe(user.getId(), category.value());
            toast = "Unfollowed " + category.label();
        } else {
            subscriptionService.subscribe(user.getId(), category.value());
            toast = "Following " + category.label();
        }

        List<BotApiMethod<?>> calls = new ArrayList<>(2);
        calls.add(answer(query, toast));
        MaybeInaccessibleMessage message = query.getMessage();
        if (message != null) {
            calls.add(EditMessageReplyMarkup.builder()
                    .chatId(message.getChatId())
                    .messageId(message.getMessageId())
                    .replyMarkup(keyboard(followed(user)))
                    .build());
        }
        return calls;
    }

    static InlineKeyboardMarkup keyboard(Set<String> followed) {
        List<InlineKeyboardRow> rows = BiorxivCategory.subscribable().stream()
                .map(category -> new InlineKeyboardRow(InlineKeyboardButton.builder()
                        .text((followed.contains(category.value()) ? FOLLOWING : "") + category.label())
                        .callbackData(BUTTON_PREFIX + category.name())
                        .build()))
                .toList();
        return new InlineKeyboardMarkup(rows);
    }

    private Set<String> followed(User user) {
        return subscriptionService.getUserSubscriptions(user.getId()).stream()
                .map(Subscription::getCategory)
                .collect(Collectors.toSet());
    }

    private static Optional<BiorxivCategory> parse(String data) {
        if (data == null || !data.startsWith(BUTTON_PREFIX)) {
            return Optional.empty();
        }
        try {
            return Optional.of(BiorxivCategory.valueOf(data.substring(BUTTON_PREFIX.length())));
        } catch (IllegalArgumentException e) {
            return Optional.empty();   // a constant renamed or removed since the keyboard was sent
        }
    }

    private static AnswerCallbackQuery answer(CallbackQuery query, String text) {
        return AnswerCallbackQuery.builder().callbackQueryId(query.getId()).text(text).build();
    }
}
