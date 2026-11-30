package com.biorxiv.bot;

import com.biorxiv.TestArticles;
import com.biorxiv.entity.Article;
import com.biorxiv.entity.Notification;
import com.biorxiv.entity.User;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.ParseMode;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationMessagesTests {

    @Test
    void messageHasTitleAuthorsCategoryDateAndDoiLink() {
        Article article = TestArticles.article("10.1101/2026.03.09.123456", 1)
                .title("Cells & <genes>")
                .authors("Doe, J.; Roe, R.; Poe, P.; Moe, M.")
                .category("cell biology")
                .publicationDate(LocalDate.of(2026, 3, 9))
                .build();
        Notification notification = Notification.builder()
                .user(User.builder().telegramId(42L).build())
                .article(article)
                .build();

        SendMessage message = NotificationMessages.of(notification);

        assertThat(message.getChatId()).isEqualTo("42");
        assertThat(message.getParseMode()).isEqualTo(ParseMode.HTML);
        assertThat(message.getText()).isEqualTo("""
                <b>Cells &amp; &lt;genes&gt;</b>
                Doe, J.; Roe, R.; Poe, P. et al.
                Cell Biology · posted 2026-03-09
                https://doi.org/10.1101/2026.03.09.123456""");
    }

    @Test
    void shortOrMissingAuthorListsAndUnknownCategories() {
        assertThat(NotificationMessages.authors(" Doe, J.;Roe, R.; ")).isEqualTo("Doe, J.; Roe, R.");
        assertThat(NotificationMessages.authors(null)).isEmpty();

        Article article = TestArticles.article("10.1101/x", 1).category("astrobiology").build();
        assertThat(NotificationMessages.text(article)).isEqualTo("""
                <b>Title</b>
                astrobiology · posted 2026-01-01
                https://doi.org/10.1101/x""");
    }
}
