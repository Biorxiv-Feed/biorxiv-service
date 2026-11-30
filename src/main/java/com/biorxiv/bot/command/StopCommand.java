package com.biorxiv.bot.command;

import com.biorxiv.bot.CommandHandler;
import com.biorxiv.bot.CommandRequest;
import com.biorxiv.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

/** Stops all notifications. Categories and the limit are kept, so /start turns everything back on. */
@Component
@Order(5)
@RequiredArgsConstructor
public class StopCommand implements CommandHandler {

    static final String STOPPED = """
            Stopped: you won't get any more articles. Your categories are kept; send /start to turn notifications \
            back on.""";
    static final String ALREADY_STOPPED = "Notifications are already stopped. Send /start to turn them back on.";

    private final UserService userService;

    @Override
    public String name() {
        return "stop";
    }

    @Override
    public String description() {
        return "Stop notifications";
    }

    @Override
    public SendMessage handle(CommandRequest request) {
        if (!request.user().getActive()) {
            return request.reply(ALREADY_STOPPED);
        }
        userService.deactivate(request.user().getId());   // logs the change
        return request.reply(STOPPED);
    }
}
