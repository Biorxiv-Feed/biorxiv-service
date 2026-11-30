package com.biorxiv.bot.command;

import com.biorxiv.bot.CommandHandler;
import com.biorxiv.bot.CommandRequest;
import com.biorxiv.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

/**
 * Shows how many more articles the user can get today. The daily limit is fixed ({@code users.daily_article_limit},
 * 5 for everyone), so arguments are ignored. "Today" is the UTC day until per-user time zones arrive (#19).
 */
@Component
@Order(4)
@RequiredArgsConstructor
public class LimitCommand implements CommandHandler {

    static final String FIXED = "The limit is the same for everyone and can't be changed.";

    private final NotificationService notificationService;

    @Override
    public String name() {
        return "limit";
    }

    @Override
    public String description() {
        return "How many articles you can still get today";
    }

    @Override
    public SendMessage handle(CommandRequest request) {
        int limit = request.user().getDailyArticleLimit();
        int remaining = notificationService.remainingDailyQuota(request.user().getId());

        String text;
        if (remaining == 0) {
            text = "You've reached today's limit of %d articles. More will come tomorrow.".formatted(limit);
        } else if (remaining >= limit) {
            text = "You can get up to %d articles today.".formatted(limit);
        } else {
            text = "You can get %d more %s today (daily limit: %d)."
                    .formatted(remaining, remaining == 1 ? "article" : "articles", limit);
        }
        if (!request.args().isEmpty()) {
            text += "\n\n" + FIXED;
        }
        return request.reply(text);
    }
}
