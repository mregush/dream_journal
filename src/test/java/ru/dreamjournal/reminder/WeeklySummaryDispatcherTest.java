package ru.dreamjournal.reminder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.dreamjournal.diary.WeeklySummary;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WeeklySummaryDispatcherTest {

    @Mock private WeeklySummaryService service;
    @Mock private WeeklySummaryDispatcher.Sender sender;

    @Test
    void schedulerWaitsForReadinessAndContinuesAfterAFailedUser() {
        var dispatcher = new WeeklySummaryDispatcher(service, sender);
        dispatcher.tick();
        verifyNoInteractions(service, sender);
        var end = LocalDate.of(2026, 12, 6);
        var delivery = new WeeklySummaryService.Delivery(84, 84,
                new WeeklySummary(end.minusDays(6), end, List.of()), UUID.randomUUID(), 1);
        when(service.enabledUsers()).thenReturn(List.of(42L, 84L));
        when(service.claim(42)).thenThrow(new IllegalStateException("unavailable"));
        when(service.claim(84)).thenReturn(Optional.of(delivery));
        when(sender.send(delivery)).thenReturn(ReminderService.Outcome.success());

        dispatcher.ready();
        dispatcher.tick();

        verify(service).finish(delivery, ReminderService.Outcome.success());
    }
}
