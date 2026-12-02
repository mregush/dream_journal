package ru.dreamjournal.telegram;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;
import org.telegram.telegrambots.meta.generics.TelegramClient;
import ru.dreamjournal.reminder.ReminderService;
import ru.dreamjournal.reminder.WeeklySummaryDispatcher;
import ru.dreamjournal.reminder.WeeklySummaryService;

import java.time.Duration;
import java.time.YearMonth;
import java.util.List;

public class TelegramWeeklySummarySender implements WeeklySummaryDispatcher.Sender {

    private static final Logger log = LoggerFactory.getLogger(TelegramWeeklySummarySender.class);
    private final TelegramClient client;

    public TelegramWeeklySummarySender(TelegramClient client) {
        this.client = client;
    }

    @Override
    public ReminderService.Outcome send(WeeklySummaryService.Delivery delivery) {
        try {
            var month = YearMonth.from(delivery.summary().end());
            client.execute(SendMessage.builder().chatId(delivery.chatId()).parseMode("HTML")
                    .text(WeeklySummaryView.text(delivery.summary()))
                    .replyMarkup(InlineKeyboardMarkup.builder().keyboard(List.of(
                            new InlineKeyboardRow(button("Календарь", "wc:" + month), button("Статистика", "wt:" + month))))
                            .build()).build());
            return ReminderService.Outcome.success();
        } catch (TelegramApiRequestException exception) {
            if (Integer.valueOf(403).equals(exception.getErrorCode())) {
                return ReminderService.Outcome.forbidden();
            }
            if (exception.getParameters() != null && exception.getParameters().getRetryAfter() != null) {
                return ReminderService.Outcome.retry(Duration.ofSeconds(Math.max(1, exception.getParameters().getRetryAfter())));
            }
            log.warn("Weekly summary request failed (code {})", exception.getErrorCode());
            return ReminderService.Outcome.retry(null);
        } catch (TelegramApiException exception) {
            log.warn("Weekly summary message delivery failed ({})", exception.getClass().getSimpleName());
            return ReminderService.Outcome.retry(null);
        }
    }

    private InlineKeyboardButton button(String text, String callback) {
        return InlineKeyboardButton.builder().text(text).callbackData(callback).build();
    }
}
