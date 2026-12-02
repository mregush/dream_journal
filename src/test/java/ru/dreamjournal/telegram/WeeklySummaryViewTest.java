package ru.dreamjournal.telegram;

import org.junit.jupiter.api.Test;
import ru.dreamjournal.diary.*;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WeeklySummaryViewTest {

    private final LocalDate end = LocalDate.of(2026, 12, 6);

    @Test
    void summarizesTheWeekAndChoosesQualityBeforeAwakenings() {
        var summary = summary(entry(0, 7, 0), entry(1, 10, 2),
                entry(3, 10, 1), entry(5, 6, 0), entry(6, 2, 1));
        assertThat(summary.bestNight().orElseThrow().entry().entryDate()).isEqualTo(end.minusDays(3));
        assertThat(WeeklySummaryView.text(summary))
                .startsWith("📊 Давайте посмотрим, как прошла неделя (30.11.2026–06.12.2026).\n\nЗа неделю")
                .doesNotContain("Недельный итог", "Давайте посмотрим, как прошла неделя.")
                .contains("5 записей",
                "Средняя оценка сна — <b>7/10</b>", "2 ночи прошли без пробуждений", "Лучший сон — в четверг");
    }

    @Test
    void tiesUseTheLatestDayAndSayItIsOneOfTheBest() {
        var summary = summary(entry(0, 8, 0), entry(1, 8, 0));
        assertThat(WeeklySummaryView.text(summary)).contains("2 записи", "Одна из лучших ночей — в воскресенье");
    }

    @Test
    void includesAllActivitiesAndEscapesCustomTextWithoutTheOtherPlaceholder() {
        var base = entry(0, 7, 0);
        var answers = base.answers().toggleActivity(BedtimeActivity.READING).toggleActivity(BedtimeActivity.WALK)
                .withActivities("<читал> & слушал");
        assertThat(WeeklySummaryView.text(summary(new SleepEntry(42, end, "Europe/Moscow", answers))))
                .contains("Перед сном: чтение, прогулка, &lt;читал&gt; &amp; слушал")
                .doesNotContain("Другое", "Перед сном: <читал>");
    }

    @Test
    void blankOtherAndSkippedActivitiesDoNotCreateAnEmptySentence() {
        for (String custom : new String[]{null, "", "  "}) {
            var base = entry(0, 7, 1);
            var entry = new SleepEntry(42, end, "Europe/Moscow", base.answers().withActivities(custom));
            assertThat(WeeklySummaryView.text(summary(entry))).doesNotContain("Перед сном:")
                    .contains("1 запись", "Ночей без пробуждений не было");
        }
    }

    @Test
    void otherTextAloneIsShownAndTheMeanUsesADecimalPoint() {
        var best = entry(1, 9, 0);
        var entry = new SleepEntry(42, best.entryDate(), "Europe/Moscow", best.answers().withActivities("Медитировал"));
        assertThat(WeeklySummaryView.text(summary(entry, entry(0, 8, 1))))
                .contains("8.5/10", "Перед сном: Медитировал", "Одна ночь прошла без пробуждений");
    }

    @Test
    void anEmptyWeekHasAShortMessageWithoutInventedMetrics() {
        assertThat(WeeklySummaryView.text(summary()))
                .startsWith("📊 Давайте посмотрим, как прошла неделя (30.11.2026–06.12.2026).")
                .contains("За эту неделю пока нет сохранённых записей", "/diary")
                .doesNotContain("Средняя оценка", "Лучший сон", "Перед сном:");
    }

    @Test
    void fivePlusIsNotTreatedAsAnExactFiveAgainstHistoricalCounts() {
        var exact = entry(1, 9, 6);
        var base = entry(0, 9, 5);
        var ranged = new SleepEntry(42, end, "Europe/Moscow", base.answers().withAwakeningsAtLeastFive());
        assertThat(WeeklySummaryView.text(summary(exact, ranged)))
                .contains("Одна из ночей с высшей оценкой", "пробуждений: 5+", "сравнить эти ночи по нему нельзя");
        assertThat(WeeklySummaryView.text(summary(entry(1, 9, 4), ranged)))
                .contains("Лучший сон — в субботу").doesNotContain("сравнить эти ночи");
    }

    private WeeklySummary summary(SleepEntry... entries) {
        return new WeeklySummary(end.minusDays(6), end, List.of(entries));
    }

    private SleepEntry entry(int daysAgo, int quality, int awakenings) {
        return new SleepEntry(42, end.minusDays(daysAgo), "Europe/Moscow",
                SleepAnswers.empty().withQuality(quality).withAwakenings(awakenings));
    }
}
