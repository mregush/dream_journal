package ru.dreamjournal.reminder;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.dreamjournal.diary.*;
import ru.dreamjournal.user.TelegramProfile;
import ru.dreamjournal.user.UserRegistrationService;

import java.time.*;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = "telegram.bot.enabled=false")
@Testcontainers
class WeeklySummaryIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired private WeeklySummaryService service;
    @Autowired private WeeklySummaryRepository deliveries;
    @Autowired private ReminderRepository users;
    @Autowired private ReminderService settings;
    @Autowired private SurveyRepository surveys;
    @Autowired private JdbcClient jdbc;
    @Autowired private UserRegistrationService registration;
    @MockitoBean private Clock clock;
    private Instant now;

    @BeforeEach
    void setUp() {
        jdbc.sql("DELETE FROM bot_users").update();
        registration.register(new TelegramProfile(42, 42, "anya", "Аня", null));
        now = Instant.parse("2026-12-06T17:00:00Z");
        when(clock.instant()).thenAnswer(call -> now);
    }

    @Test
    void sundayAtTwentyUsesTheUsersZoneAndIsIndependentOfDailyReminders() {
        settings.action(42, "zone:Europe/Amsterdam");
        assertThat(settings.open(42).enabled()).isFalse();
        now = Instant.parse("2026-12-06T18:59:59Z");
        assertThat(service.claim(42)).isEmpty();
        now = now.plusSeconds(1);
        var delivery = service.claim(42).orElseThrow();
        assertThat(delivery.summary().start()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(delivery.summary().end()).isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(delivery.summary().entries()).isEmpty();
        assertThat(delivery.chatId()).isEqualTo(42);
        service.finish(delivery, ReminderService.Outcome.success());
        var restarted = new WeeklySummaryService(deliveries, users, surveys, clock,
                new DiaryConfiguration.Properties(ZoneId.of("Europe/Moscow")),
                new WeeklySummaryProperties(DayOfWeek.SUNDAY, LocalTime.of(20, 0)));
        assertThat(restarted.claim(42)).isEmpty();
        settings.action(42, "weekly-disable");
        settings.action(42, "weekly-enable");
        settings.action(42, "zone:Europe/Moscow");
        assertThat(service.claim(42)).isEmpty();
        now = now.plus(Duration.ofDays(7));
        assertThat(service.claim(42).orElseThrow().summary().end()).isEqualTo(LocalDate.of(2026, 12, 13));
    }

    @Test
    void readsOnlySavedEntriesOfThisUserFromMondayThroughSundayAcrossMonthBoundaries() {
        save(42, "2026-11-29", 1, 0);
        save(42, "2026-11-30", 8, 2);
        save(42, "2026-12-01", 10, 3);
        save(42, "2026-12-05", 10, 1);
        save(42, "2026-12-06", 7, 0);
        save(42, "2026-12-07", 1, 0);
        registration.register(new TelegramProfile(84, 84, null, "Иван", null));
        save(84, "2026-12-02", 1, 0);

        var summary = service.claim(42).orElseThrow().summary();

        assertThat(summary.entries()).hasSize(4).allMatch(entry -> entry.userId() == 42);
        assertThat(summary.averageQuality()).isEqualTo(8.75);
        assertThat(summary.uninterruptedNights()).isEqualTo(1);
        assertThat(summary.bestNight().orElseThrow().entry().entryDate()).isEqualTo(LocalDate.of(2026, 12, 5));
    }

    @Test
    void defaultZoneWorksWithoutDailySettingsAndSundayIsLocalEvenWhenUtcIsAlreadyMonday() {
        now = Instant.parse("2026-12-06T16:59:59Z");
        assertThat(service.claim(42)).isEmpty();
        now = now.plusSeconds(1);
        assertThat(service.claim(42)).isPresent();
        registration.register(new TelegramProfile(84, 84, null, "Иван", null));
        settings.action(84, "zone:America/New_York");
        now = Instant.parse("2026-12-07T01:00:00Z");
        assertThat(service.claim(42)).isEmpty();
        assertThat(service.claim(84).orElseThrow().summary().end()).isEqualTo(LocalDate.of(2026, 12, 6));
    }

    @Test
    void catchesUpLaterOnSundayButDoesNotSendPastWeeksOnMonday() {
        now = Instant.parse("2026-12-06T20:59:59Z");
        assertThat(service.claim(42)).isPresent();
        now = now.plusSeconds(1);
        assertThat(service.claim(42)).isEmpty();
        now = Instant.parse("2026-12-12T18:00:00Z");
        assertThat(service.claim(42)).isEmpty();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM weekly_summary_deliveries").query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void weeklyToggleDoesNotAffectDailySettingsAndSurvivesRegistration() {
        settings.action(42, "time:08:30");
        assertThat(settings.open(42).weeklyEnabled()).isTrue();
        settings.action(42, "weekly-disable");
        registration.register(new TelegramProfile(42, 42, "anya", "Анна", null));
        assertThat(settings.open(42).weeklyEnabled()).isFalse();
        assertThat(settings.open(42).enabled()).isTrue();
        assertThat(service.enabledUsers()).isEmpty();
        assertThat(service.claim(42)).isEmpty();
        settings.action(42, "weekly-enable");
        settings.action(42, "disable");
        assertThat(service.enabledUsers()).containsExactly(42L);
        assertThat(service.claim(42)).isPresent();
    }

    @Test
    void aWeekCrossingTheYearBoundaryKeepsAllSevenDates() {
        now = Instant.parse("2027-01-03T17:00:00Z");
        save(42, "2026-12-27", 1, 0);
        save(42, "2026-12-28", 7, 0);
        save(42, "2026-12-31", 8, 1);
        save(42, "2027-01-03", 9, 0);
        save(42, "2027-01-04", 1, 0);
        var summary = service.claim(42).orElseThrow().summary();
        assertThat(summary.start()).isEqualTo(LocalDate.of(2026, 12, 28));
        assertThat(summary.end()).isEqualTo(LocalDate.of(2027, 1, 3));
        assertThat(summary.entries()).hasSize(3);
        assertThat(summary.averageQuality()).isEqualTo(8);
    }

    @Test
    void retriesRespectServerDelayAndExpiredLeasesRejectStaleWorkers() {
        var first = service.claim(42).orElseThrow();
        service.finish(first, ReminderService.Outcome.retry(Duration.ofMinutes(10)));
        now = now.plusSeconds(599);
        assertThat(service.claim(42)).isEmpty();
        now = now.plusSeconds(1);
        var second = service.claim(42).orElseThrow();
        assertThat(second.attempt()).isEqualTo(2);
        now = now.plusSeconds(300);
        var recovered = service.claim(42).orElseThrow();
        service.finish(second, ReminderService.Outcome.success());
        assertThat(jdbc.sql("SELECT sent_at IS NULL FROM weekly_summary_deliveries").query(Boolean.class).single()).isTrue();
        service.finish(recovered, ReminderService.Outcome.success());
        assertThat(service.claim(42)).isEmpty();
    }

    @Test
    void forbiddenDisablesBothKindsOfNotificationsWithoutChangingTimeOrZone() {
        settings.action(42, "time:08:30");
        service.finish(service.claim(42).orElseThrow(), ReminderService.Outcome.forbidden());
        var saved = settings.open(42);
        assertThat(saved.weeklyEnabled()).isFalse();
        assertThat(saved.enabled()).isFalse();
        assertThat(saved.time()).isEqualTo(LocalTime.of(8, 30));
        assertThat(saved.zone()).isEqualTo(ZoneId.of("Europe/Moscow"));
    }

    @Test
    void concurrentWorkersCannotClaimTheSameWeek() {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = CompletableFuture.supplyAsync(() -> service.claim(42), executor);
            var b = CompletableFuture.supplyAsync(() -> service.claim(42), executor);
            assertThat(Stream.of(a.join(), b.join()).filter(Optional::isPresent).count()).isEqualTo(1);
        }
    }

    @Test
    void aWednesdayScheduleIncludesSevenDaysFromThursdayThroughWednesday() {
        var wednesday = new WeeklySummaryService(deliveries, users, surveys, clock,
                new DiaryConfiguration.Properties(ZoneId.of("Europe/Moscow")),
                new WeeklySummaryProperties(DayOfWeek.WEDNESDAY, LocalTime.of(14, 39)));
        save(42, "2026-11-25", 1, 0);
        save(42, "2026-11-26", 7, 0);
        save(42, "2026-11-29", 9, 0);
        save(42, "2026-11-30", 7, 0);
        save(42, "2026-12-01", 8, 1);
        save(42, "2026-12-02", 9, 0);
        save(42, "2026-12-03", 1, 0);
        now = Instant.parse("2026-12-02T11:38:59Z");
        assertThat(wednesday.claim(42)).isEmpty();
        now = now.plusSeconds(1);

        var delivery = wednesday.claim(42).orElseThrow();

        assertThat(delivery.summary().start()).isEqualTo(LocalDate.of(2026, 11, 26));
        assertThat(delivery.summary().end()).isEqualTo(LocalDate.of(2026, 12, 2));
        assertThat(delivery.summary().entries()).hasSize(5);
        assertThat(delivery.summary().averageQuality()).isEqualTo(8);
        assertThat(jdbc.sql("SELECT week_end FROM weekly_summary_deliveries").query(LocalDate.class).single())
                .isEqualTo(delivery.summary().end());
        wednesday.finish(delivery, ReminderService.Outcome.success());
        assertThat(wednesday.claim(42)).isEmpty();
        now = Instant.parse("2026-12-06T17:00:00Z");
        var sunday = service.claim(42).orElseThrow();
        assertThat(sunday.summary().start()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(sunday.summary().end()).isEqualTo(LocalDate.of(2026, 12, 6));
    }

    @Test
    void aMidweekRetryFinishesTheSamePeriodRowAndAnEmptySummaryAlsoWorks() {
        var wednesday = new WeeklySummaryService(deliveries, users, surveys, clock,
                new DiaryConfiguration.Properties(ZoneId.of("Europe/Moscow")),
                new WeeklySummaryProperties(DayOfWeek.WEDNESDAY, LocalTime.of(14, 39)));
        now = Instant.parse("2026-12-02T11:39:00Z");
        var delivery = wednesday.claim(42).orElseThrow();
        assertThat(delivery.summary().entries()).isEmpty();
        wednesday.finish(delivery, ReminderService.Outcome.retry(Duration.ofMinutes(2)));
        now = now.plusSeconds(119);
        assertThat(wednesday.claim(42)).isEmpty();
        now = now.plusSeconds(1);
        var retry = wednesday.claim(42).orElseThrow();
        assertThat(retry.attempt()).isEqualTo(2);
        assertThat(retry.summary().end()).isEqualTo(delivery.summary().end());
        wednesday.finish(retry, ReminderService.Outcome.success());
        assertThat(wednesday.claim(42)).isEmpty();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM weekly_summary_deliveries WHERE sent_at IS NOT NULL")
                .query(Long.class).single()).isEqualTo(1);
    }

    private void save(long userId, String date, int quality, int awakenings) {
        var answers = SleepAnswers.empty().withQuality(quality).withDuration(SleepDurationRange.SIX_TO_NINE)
                .withAwakenings(awakenings).toggle(BedtimeState.RELAXED);
        surveys.saveEntry(new SleepEntry(userId, LocalDate.parse(date), "Europe/Moscow", answers));
    }
}
