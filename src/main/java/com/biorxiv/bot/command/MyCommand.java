package com.biorxiv.bot.command;

import com.biorxiv.bot.CommandHandler;
import com.biorxiv.bot.CommandRequest;
import com.biorxiv.entity.Subscription;
import com.biorxiv.entity.User;
import com.biorxiv.service.SubscriptionService;
import com.biorxiv.util.BiorxivCategory;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.List;
import java.util.stream.Collectors;

/** The user's categories, daily limit and whether notifications are on. */
@Component
@Order(3)
@RequiredArgsConstructor
public class MyCommand implements CommandHandler {

    static final String NO_CATEGORIES = "You don't follow any categories yet. Pick some with /categories.";
    static final String STOPPED = "Notifications are stopped. Send /start to turn them back on.";

    private final SubscriptionService subscriptionService;

    @Override
    public String name() {
        return "my";
    }

    @Override
    public String description() {
        return "Show your categories and daily limit";
    }

    @Override
    public SendMessage handle(CommandRequest request) {
        User user = request.user();
        List<Subscription> subscriptions = subscriptionService.getUserSubscriptions(user.getId());

        StringBuilder text = new StringBuilder();
        if (subscriptions.isEmpty()) {
            text.append(NO_CATEGORIES);
        } else {
            text.append("You follow ").append(subscriptions.size())
                    .append(subscriptions.size() == 1 ? " category:\n" : " categories:\n")
                    .append(subscriptions.stream()
                            .map(subscription -> "• " + label(subscription.getCategory()))
                            .collect(Collectors.joining("\n")))
                    .append("\n\nChange them with /categories.");
        }
        text.append("\n\nDaily limit: ").append(user.getDailyArticleLimit())
                .append(" articles (/limit shows how many are left today).");
        if (!user.getActive()) {
            text.append("\n\n").append(STOPPED);
        }
        return request.reply(text.toString());
    }

    private static String label(String category) {
        return BiorxivCategory.find(category).map(BiorxivCategory::label).orElse(category);
    }
}
