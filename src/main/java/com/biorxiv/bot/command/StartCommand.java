package com.biorxiv.bot.command;

import com.biorxiv.bot.CommandHandler;
import com.biorxiv.bot.CommandRequest;
import com.biorxiv.entity.User;
import com.biorxiv.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

/** Registers the user (or reactivates them after /stop) and explains how to get started. */
@Component
@Order(1)
@RequiredArgsConstructor
public class StartCommand implements CommandHandler {

    static final String WELCOME = """
            Welcome to bioRxiv Daily! Every day I send you new bioRxiv preprints from the categories you follow.

            1. Pick your categories: /categories
            2. Get up to %d new articles a day; /limit shows how many are left today

            All commands: /help

            This is an unofficial project, not affiliated with bioRxiv or CSHL.""";

    static final String WELCOME_BACK = """
            Welcome back! Notifications are on again for your categories (/my).""";

    private final UserService userService;

    @Override
    public String name() {
        return "start";
    }

    @Override
    public String description() {
        return "Start getting new preprints";
    }

    @Override
    public SendMessage handle(CommandRequest request) {
        boolean wasStopped = !request.user().getActive();
        User user = userService.registerOrUpdate(request.user().getTelegramId(), request.username());
        if (wasStopped) {
            return request.reply(WELCOME_BACK);   // UserService logs the reactivation
        }
        return request.reply(WELCOME.formatted(user.getDailyArticleLimit()));
    }
}
