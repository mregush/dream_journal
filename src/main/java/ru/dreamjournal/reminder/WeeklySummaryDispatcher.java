package ru.dreamjournal.reminder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

public class WeeklySummaryDispatcher {

    private static final Logger log = LoggerFactory.getLogger(WeeklySummaryDispatcher.class);
    private final WeeklySummaryService service;
    private final Sender sender;
    private volatile boolean ready;

    public WeeklySummaryDispatcher(WeeklySummaryService service, Sender sender) {
        this.service = service;
        this.sender = sender;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ready() {
        ready = true;
    }

    @Scheduled(fixedDelayString = "${reminders.poll-interval-ms:30000}", initialDelayString = "${reminders.poll-interval-ms:30000}")
    public void tick() {
        if (ready) {
            dispatch();
        }
    }

    public void dispatch() {
        for (long userId : service.enabledUsers()) {
            try {
                service.claim(userId).ifPresent(delivery -> service.finish(delivery, sender.send(delivery)));
            } catch (RuntimeException exception) {
                log.warn("Weekly summary delivery failed ({})", exception.getMessage());
            }
        }
    }

    @FunctionalInterface
    public interface Sender {
        ReminderService.Outcome send(WeeklySummaryService.Delivery delivery);
    }
}
