package com.biorxiv.bot;

import com.biorxiv.bot.command.CategoriesCommand;
import com.biorxiv.entity.User;
import com.biorxiv.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.botapimethods.BotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.commands.BotCommand;
import org.telegram.telegrambots.meta.api.objects.message.Message;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Routes private-chat messages to the {@link CommandHandler} named by their command, and button taps to
 * {@link CategoriesCommand}. {@code /help}, unknown commands and plain text are answered here, from the same
 * handler list that {@link #menu()} registers with Telegram, so the two never disagree.
 * <p>
 * The sender is registered on first contact with any command, so every handler gets a {@link User}.
 * Logging: one INFO line per command, button tap and unknown input (ids only; the command text of unknown
 * commands at DEBUG); ERROR with the stack trace if a handler fails, and the user gets a short apology.
 */
@Slf4j
@Component
public class BotCommandDispatcher {

    static final String HELP = "help";
    static final String HELP_DESCRIPTION = "Show all commands";
    static final String UNKNOWN_COMMAND = "I don't know that command. Send /help to see what I can do.";
    static final String NOT_A_COMMAND = "I only understand commands. Send /help to see what I can do.";
    static final String FAILED = "Sorry, something went wrong on my side. Please try again later.";

    /** Telegram's rule for command names in the menu. */
    private static final Pattern COMMAND_NAME = Pattern.compile("[a-z0-9_]{1,32}");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private final Map<String, CommandHandler> handlers = new LinkedHashMap<>();
    private final CategoriesCommand categories;
    private final UserService userService;

    /** @param handlers in menu order (Spring sorts the injected list by {@code @Order}) */
    public BotCommandDispatcher(List<CommandHandler> handlers, CategoriesCommand categories, UserService userService) {
        for (CommandHandler handler : handlers) {
            String name = handler.name();
            if (!COMMAND_NAME.matcher(name).matches() || name.equals(HELP)) {
                throw new IllegalStateException("Invalid bot command name '" + name + "' in " + handler.getClass());
            }
            if (this.handlers.putIfAbsent(name, handler) != null) {
                throw new IllegalStateException("Two handlers for bot command /" + name);
            }
        }
        this.categories = categories;
        this.userService = userService;
    }

    /** The reply to a message, or empty if the bot doesn't answer it (not a private chat). */
    public Optional<SendMessage> onMessage(Message message) {
        Long chatId = message.getChatId();
        if (!message.isUserMessage() || message.getFrom() == null) {
            log.debug("Ignored message in non-private chat [{}]", chatId);
            return Optional.empty();
        }
        long telegramId = message.getFrom().getId();
        String text = message.hasText() ? message.getText().strip() : "";
        if (!text.startsWith("/")) {
            log.info("Message without a command from telegramId={}: replied with a hint", telegramId);
            return Optional.of(reply(chatId, NOT_A_COMMAND));
        }

        String[] parts = WHITESPACE.split(text, 2);
        String name = commandName(parts[0]);
        String args = parts.length > 1 ? parts[1].strip() : "";
        if (name.equals(HELP)) {
            log.info("Command /help from telegramId={}", telegramId);
            return Optional.of(reply(chatId, helpText()));
        }
        CommandHandler handler = handlers.get(name);
        if (handler == null) {
            log.info("Unknown command from telegramId={}: replied with a hint", telegramId);
            log.debug("Unknown command text [{}]", BiorxivTelegramBot.preview(parts[0]));
            return Optional.of(reply(chatId, UNKNOWN_COMMAND));
        }

        long started = System.nanoTime();
        String username = message.getFrom().getUserName();
        User user = findOrRegister(telegramId, username);
        try {
            SendMessage reply = handler.handle(new CommandRequest(user, chatId, username, args));
            log.info("Command /{} from user id={} handled in {} ms", name, user.getId(), millisSince(started));
            return Optional.of(reply);
        } catch (RuntimeException e) {
            log.error("Command /{} from user id={} failed", name, user.getId(), e);
            return Optional.of(reply(chatId, FAILED));
        }
    }

    /** Calls answering a tap on an inline button: always an answer to the tap, plus any message edits. */
    public List<BotApiMethod<?>> onButton(CallbackQuery query) {
        long started = System.nanoTime();
        long telegramId = query.getFrom().getId();
        String data = query.getData();
        if (data == null || !data.startsWith(CategoriesCommand.BUTTON_PREFIX)) {
            log.warn("Unknown button from telegramId={}", telegramId);
            return List.of(answer(query, CategoriesCommand.OUTDATED_BUTTON));
        }
        User user = findOrRegister(telegramId, query.getFrom().getUserName());
        try {
            List<BotApiMethod<?>> calls = categories.onButton(user, query);
            log.info("Category button from user id={} handled in {} ms", user.getId(), millisSince(started));
            return calls;
        } catch (RuntimeException e) {
            log.error("Category button from user id={} failed", user.getId(), e);
            return List.of(answer(query, FAILED));
        }
    }

    /** Commands for Telegram's menu (setMyCommands), in the same order as {@code /help}. */
    public List<BotCommand> menu() {
        return Stream.concat(
                        handlers.values().stream().map(handler -> new BotCommand(handler.name(), handler.description())),
                        Stream.of(new BotCommand(HELP, HELP_DESCRIPTION)))
                .toList();
    }

    String helpText() {
        return menu().stream()
                .map(command -> "/" + command.getCommand() + " – " + command.getDescription())
                .collect(Collectors.joining("\n", "What I can do:\n", ""));
    }

    /** {@code /Limit@biorxiv_daily_bot} → {@code limit}: Telegram may append the bot's username. */
    private static String commandName(String token) {
        String name = token.substring(1);
        int at = name.indexOf('@');
        return (at >= 0 ? name.substring(0, at) : name).toLowerCase(Locale.ROOT);
    }

    private User findOrRegister(long telegramId, String username) {
        return userService.findByTelegramId(telegramId)
                .orElseGet(() -> userService.registerOrUpdate(telegramId, username));
    }

    private static SendMessage reply(Long chatId, String text) {
        return SendMessage.builder().chatId(chatId).text(text).build();
    }

    private static AnswerCallbackQuery answer(CallbackQuery query, String text) {
        return AnswerCallbackQuery.builder().callbackQueryId(query.getId()).text(text).build();
    }

    private static long millisSince(long startedNanos) {
        return Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
    }
}
