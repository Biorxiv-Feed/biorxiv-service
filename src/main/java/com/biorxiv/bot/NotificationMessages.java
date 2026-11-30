package com.biorxiv.bot;

import com.biorxiv.entity.Article;
import com.biorxiv.entity.Notification;
import com.biorxiv.util.BiorxivCategory;
import org.telegram.telegrambots.meta.api.methods.ParseMode;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Arrays;
import java.util.List;

/**
 * The Telegram message for a notification (HTML parse mode):
 * <pre>
 * <b>Title</b>
 * Doe, J.; Roe, R.; Poe, P. et al.
 * Genomics · posted 2026-03-09
 * https://doi.org/10.1101/2026.03.09.123456
 * </pre>
 */
public final class NotificationMessages {

    /** Authors shown before "et al."; bioRxiv author lists can run to hundreds of names. */
    static final int MAX_AUTHORS = 3;
    static final String DOI_URL = "https://doi.org/";

    private NotificationMessages() {
    }

    public static SendMessage of(Notification notification) {
        return SendMessage.builder()
                .chatId(notification.getUser().getTelegramId())
                .text(text(notification.getArticle()))
                .parseMode(ParseMode.HTML)
                .build();
    }

    static String text(Article article) {
        StringBuilder text = new StringBuilder()
                .append("<b>").append(escape(article.getTitle())).append("</b>\n");
        String authors = authors(article.getAuthors());
        if (!authors.isEmpty()) {
            text.append(escape(authors)).append('\n');
        }
        return text.append(escape(categoryLabel(article.getCategory())))
                .append(" · posted ").append(article.getPublicationDate()).append('\n')
                .append(escape(DOI_URL + article.getDoi()))
                .toString();
    }

    /** bioRxiv lists authors as "Doe, J.; Roe, R."; longer lists are cut to {@value #MAX_AUTHORS} plus "et al.". */
    static String authors(String authors) {
        if (authors == null) {
            return "";
        }
        List<String> names = Arrays.stream(authors.split(";")).map(String::strip).filter(name -> !name.isEmpty()).toList();
        if (names.size() <= MAX_AUTHORS) {
            return String.join("; ", names);
        }
        return String.join("; ", names.subList(0, MAX_AUTHORS)) + " et al.";
    }

    private static String categoryLabel(String category) {
        return BiorxivCategory.find(category).map(BiorxivCategory::label).orElse(category);
    }

    /** The three characters Telegram's HTML mode requires escaped. */
    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
