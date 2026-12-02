package ru.dreamjournal.telegram;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.ApiResponse;
import org.telegram.telegrambots.meta.api.objects.ResponseParameters;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;
import org.telegram.telegrambots.meta.generics.TelegramClient;
import ru.dreamjournal.diary.WeeklySummary;
import ru.dreamjournal.reminder.ReminderService;
import ru.dreamjournal.reminder.WeeklySummaryService;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TelegramWeeklySummarySenderTest {

    @Mock private TelegramClient client;
    private final WeeklySummaryService.Delivery delivery = new WeeklySummaryService.Delivery(42, 84,
            new WeeklySummary(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 6), List.of()), UUID.randomUUID(), 1);

    @Test
    void sendsToTheChatWithCalendarAndStatisticsButtonsThatOpenNewMessages() throws Exception {
        assertThat(new TelegramWeeklySummarySender(client).send(delivery)).isEqualTo(ReminderService.Outcome.success());
        var captor = ArgumentCaptor.forClass(SendMessage.class);
        verify(client).execute(captor.capture());
        assertThat(captor.getValue().getChatId()).isEqualTo("84");
        assertThat(captor.getValue().getText()).isEqualTo(WeeklySummaryView.text(delivery.summary()));
        assertThat(captor.getValue().getParseMode()).isEqualTo("HTML");
        var keyboard = (InlineKeyboardMarkup) captor.getValue().getReplyMarkup();
        keyboard.validate();
        assertThat(keyboard.getKeyboard().stream().flatMap(List::stream).map(
            InlineKeyboardButton::getCallbackData))
                .containsExactly("wc:2026-12", "wt:2026-12");
        assertThat(keyboard.getKeyboard().stream().flatMap(List::stream).map(
            InlineKeyboardButton::getText))
                .containsExactly("Календарь", "Статистика");
    }

    @Test
    void forbiddenStopsNotifications() throws Exception {
        doThrow(error(403, null)).when(client).execute(any(SendMessage.class));
        assertThat(new TelegramWeeklySummarySender(client).send(delivery)).isEqualTo(ReminderService.Outcome.forbidden());
    }

    @Test
    void floodControlPreservesTelegramRetryDelay() throws Exception {
        doThrow(error(429, 120)).when(client).execute(any(SendMessage.class));
        assertThat(new TelegramWeeklySummarySender(client).send(delivery))
                .isEqualTo(ReminderService.Outcome.retry(Duration.ofSeconds(120)));
    }

    @Test
    void networkFailureIsRetried() throws Exception {
        doThrow(new TelegramApiException("unavailable")).when(client).execute(any(SendMessage.class));
        assertThat(new TelegramWeeklySummarySender(client).send(delivery)).isEqualTo(ReminderService.Outcome.retry(null));
    }

    private TelegramApiRequestException error(int code, Integer retry) {
        return new TelegramApiRequestException("unavailable", ApiResponse.builder().ok(false).errorCode(code)
                .errorDescription("unavailable").parameters(new ResponseParameters(null, retry)).build());
    }
}
