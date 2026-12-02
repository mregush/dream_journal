package ru.dreamjournal.reminder;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.dreamjournal.diary.DiaryConfiguration;
import ru.dreamjournal.diary.SurveyRepository;
import ru.dreamjournal.diary.WeeklySummary;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class WeeklySummaryService {

    private final WeeklySummaryRepository repository;
    private final ReminderRepository users;
    private final SurveyRepository surveys;
    private final Clock clock;
    private final ZoneId defaultZone;
    private final WeeklySummaryProperties schedule;

    public WeeklySummaryService(WeeklySummaryRepository repository, ReminderRepository users, SurveyRepository surveys,
                                Clock clock, DiaryConfiguration.Properties properties, WeeklySummaryProperties schedule) {
        this.repository = repository;
        this.users = users;
        this.surveys = surveys;
        this.clock = clock;
        this.defaultZone = properties.defaultTimeZone();
        this.schedule = schedule;
    }

    public List<Long> enabledUsers() {
        return repository.enabledUsers();
    }

    @Transactional
    public Optional<Delivery> claim(long userId) {
        var found = users.lockUser(userId);
        if (found.isEmpty() || !found.get().weeklyEnabled()) {
            return Optional.empty();
        }
        var user = found.get();
        var now = clock.instant();
        var local = now.atZone(user.zone() == null ? defaultZone : ZoneId.of(user.zone()));
        if (local.getDayOfWeek() != schedule.day() || local.toLocalTime().isBefore(schedule.time())) {
            return Optional.empty();
        }
        var end = local.toLocalDate();
        UUID token = UUID.randomUUID();
        return repository.claim(userId, end, now, token).map(attempt -> {
            var start = end.minusDays(6);
            var summary = new WeeklySummary(start, end, surveys.findEntries(userId, start, end));
            return new Delivery(userId, user.chatId(), summary, token, attempt);
        });
    }

    @Transactional
    public void finish(Delivery delivery, ReminderService.Outcome outcome) {
        if (users.lockUser(delivery.userId()).isEmpty()) {
            return;
        }
        var now = clock.instant();
        var retry = Duration.ofSeconds(Math.min(3600, 60L << Math.min(delivery.attempt() - 1, 6)));
        if (outcome.retryAfter() != null && outcome.retryAfter().compareTo(retry) > 0) {
            retry = outcome.retryAfter();
        }
        if (repository.finish(delivery, now, outcome.sent(), now.plus(retry)) && outcome.blocked()) {
            users.disableNotifications(delivery.userId());
        }
    }

    public record Delivery(long userId, long chatId, WeeklySummary summary, UUID token, int attempt) { }
}
