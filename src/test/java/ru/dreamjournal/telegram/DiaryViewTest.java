package ru.dreamjournal.telegram;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.dreamjournal.diary.BedtimeState;
import ru.dreamjournal.diary.DiaryCallback;
import ru.dreamjournal.diary.DiaryDay;
import ru.dreamjournal.diary.DiaryMonth;
import ru.dreamjournal.diary.MonthlyStatistics;
import ru.dreamjournal.diary.SleepAnswers;
import ru.dreamjournal.diary.SleepDuration;
import ru.dreamjournal.diary.SleepDurationRange;
import ru.dreamjournal.diary.SleepEntry;
import ru.dreamjournal.diary.SurveyResult;
import ru.dreamjournal.diary.SurveySession;
import ru.dreamjournal.diary.SurveyStep;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DiaryViewTest {

    private final DiaryView view = new DiaryView(new SurveyView());
    private final LocalDate today = LocalDate.of(2026, 11, 23);

    @ParameterizedTest
    @CsvSource({"2026-11, 30", "2024-02, 29", "2025-02, 28"})
    void calendarAlignsWeekdaysAndIncludesEveryDayExactlyOnce(String selected, int days) {
        YearMonth month = YearMonth.parse(selected);
        var screen = view.render(new SurveyResult.Calendar(period(month, List.of(), null)));
        var rows = screen.keyboard().getKeyboard();

        assertThat(rows.getFirst().stream().map(InlineKeyboardButton::getText))
                .containsExactly("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс");
        int offset = month.atDay(1).getDayOfWeek().getValue() - 1;
        assertThat(rows.get(1).get(offset).getCallbackData()).isEqualTo("day:" + month.atDay(1));
        var dates = rows.stream().flatMap(java.util.Collection::stream)
                .map(button -> DiaryCallback.parse(button.getCallbackData()).orElseThrow())
                .filter(callback -> callback.action() == DiaryCallback.Action.DAY).map(DiaryCallback::date).toList();
        assertThat(dates).hasSize(days).doesNotHaveDuplicates();
        assertThat(dates.getFirst()).isEqualTo(month.atDay(1));
        assertThat(dates.getLast()).isEqualTo(month.atEndOfMonth());
        int weeks = (offset + days + 6) / 7;
        assertThat(rows.subList(1, weeks + 1)).allSatisfy(row -> assertThat(row).hasSize(7));
    }

    @Test
    void calendarKeepsDayLabelsCompactAndShowsTodayAboveTheGrid() {
        var original = entry(today, SleepDuration.selected(SleepDurationRange.SEVEN_TO_EIGHT));
        var yesterday = new SleepEntry(42, today.minusDays(1), "Europe/Moscow", original.answers().withQuality(4));
        var entry = new SleepEntry(42, today, "Europe/Moscow", original.answers().withQuality(5));
        var draft = new SurveySession(42, UUID.randomUUID(), today, "Europe/Moscow", SurveyStep.EDIT, 1, false, entry.answers().withQuality(1));

        var screen = view.render(new SurveyResult.Calendar(period(YearMonth.from(today), List.of(yesterday, entry), draft)));

        assertThat(buttons(screen).stream().filter(button -> button.getCallbackData().equals("day:" + today))
                .map(InlineKeyboardButton::getText)).containsExactly("23✓");
        assertThat(buttons(screen).stream().filter(button -> button.getCallbackData().equals("day:" + today.minusDays(1)))
                .map(InlineKeyboardButton::getText)).containsExactly("22🔺");
        assertThat(screen.text()).contains("Сегодня: <b>23 ноября</b>", "✓ запись", "🔺 качество сна ниже 5");
        assertThat(buttons(screen).stream().filter(button -> button.getCallbackData().startsWith("day:"))
                .map(InlineKeyboardButton::getText)).allSatisfy(label -> assertThat(label.codePointCount(0, label.length())).isLessThanOrEqualTo(3));

        var draftOnly = view.render(new SurveyResult.Calendar(period(YearMonth.from(today), List.of(), draft)));
        assertThat(buttons(draftOnly).stream().filter(button -> button.getCallbackData().equals("day:" + today))
                .map(InlineKeyboardButton::getText)).containsExactly("23");
        var savedToday = view.render(new SurveyResult.Calendar(period(YearMonth.from(today), List.of(entry), null)));
        assertThat(buttons(savedToday).stream().filter(button -> button.getCallbackData().equals("day:" + today))
                .map(InlineKeyboardButton::getText)).containsExactly("23✓");
    }

    @Test
    void navigationCrossesYearBoundaryAndDoesNotOfferFutureMonths() {
        var december = view.render(new SurveyResult.Calendar(period(YearMonth.of(2025, 12), List.of(), null)));
        assertThat(december.text()).doesNotContain("Сегодня:");
        assertThat(buttons(december).stream().map(InlineKeyboardButton::getCallbackData))
                .contains("c:2025-11", "c:2026-01", "c:2026-11", "t:2025-12");

        var current = view.render(new SurveyResult.Calendar(period(YearMonth.from(today), List.of(), null)));
        assertThat(buttons(current).stream().map(InlineKeyboardButton::getCallbackData)).doesNotContain("c:2026-12");
        var january = view.render(new SurveyResult.Calendar(period(YearMonth.of(1, 1), List.of(), null)));
        assertThat(buttons(january).stream().map(InlineKeyboardButton::getCallbackData)).doesNotContain("c:0000-12");
    }

    @Test
    void dayCardReturnsToTheSameMonthAndFutureDayHasNoWriteButtons() {
        LocalDate past = LocalDate.of(2026, 10, 25);
        var filled = view.render(new SurveyResult.Day(new DiaryDay(past, today, "Europe/Moscow",
                entry(past, SleepDuration.legacy(450)), null)));
        assertThat(filled.text()).contains("25.10.2026", "7ч 30 мин");
        assertThat(buttons(filled).stream().map(InlineKeyboardButton::getCallbackData))
                .contains("e:2026-10-25:edit", "c:2026-10", "t:2026-10");

        var future = view.render(new SurveyResult.Day(new DiaryDay(today.plusDays(1), today, "Europe/Moscow", null, null)));
        assertThat(future.text()).contains("ещё не наступил");
        assertThat(buttons(future).stream().map(InlineKeyboardButton::getCallbackData))
                .noneMatch(data -> data.startsWith("add:") || data.startsWith("e:"));
    }

    @Test
    void emptyDayOffersAddAndDraftDayOffersContinue() {
        var empty = view.render(new SurveyResult.Day(new DiaryDay(today, today, "Europe/Moscow", null, null)));
        assertThat(buttons(empty).stream().map(InlineKeyboardButton::getText)).contains("Добавить запись");
        var draft = new SurveySession(42, UUID.randomUUID(), today, "Europe/Moscow", SurveyStep.DURATION, 1, false, SleepAnswers.empty().withQuality(8));
        var unfinished = view.render(new SurveyResult.Day(new DiaryDay(today, today, "Europe/Moscow", null, draft)));
        assertThat(buttons(unfinished).stream().map(InlineKeyboardButton::getText)).contains("Добавить запись");
        assertThat(buttons(unfinished).stream().map(InlineKeyboardButton::getCallbackData)).contains("add:" + today);
    }

    @Test
    void allScreensFitTelegramLimitsAndStatisticsKeepLegacyDurationsSeparate() throws Exception {
        var entries = new ArrayList<SleepEntry>();
        for (int day = 1; day <= 31; day++) {
            entries.add(entry(LocalDate.of(2026, 10, day), day == 31
                    ? SleepDuration.selected(SleepDurationRange.TWELVE_PLUS) : SleepDuration.legacy(day * 45)));
        }
        var period = period(YearMonth.of(2026, 10), entries, null);
        var stats = view.render(new SurveyResult.Statistics(MonthlyStatistics.calculate(period)));
        assertThat(stats.text()).contains("Среднее качество сна: <b>8.0</b>",
                "Среднее число пробуждений: <b>0.0</b>",
                "<b>Длительность сна:</b>", "12+ч — <b>1 ночь</b>",
                "<b>Прежние записи с точной длительностью:</b>", "7ч 30 мин — <b>1 ночь</b>",
                "<b>Состояние перед сном:</b>", "Расслабленное — <b>31 ночь</b>",
                "Одна ночь может учитываться в нескольких состояниях.")
                .doesNotContain("/10", "Среднее ощущение отдыха", "Незавершённых записей");
        var day = new DiaryDay(entries.getFirst().entryDate(), today, "Europe/Moscow", entries.getFirst(), null);
        for (var result : List.of(new SurveyResult.Calendar(period), new SurveyResult.Statistics(MonthlyStatistics.calculate(period)),
                new SurveyResult.Day(day))) {
            var screen = view.render(result);
            assertThat(screen.text().length()).isLessThanOrEqualTo(4096);
            assertThat(screen.text()).doesNotContain("Europe/Moscow");
            screen.keyboard().validate();
            buttons(screen).forEach(button -> assertThat(button.getCallbackData().getBytes(StandardCharsets.UTF_8).length)
                    .isLessThanOrEqualTo(64));
        }
    }

    @ParameterizedTest
    @CsvSource({"1, ночь", "2, ночи", "4, ночи", "5, ночей", "11, ночей", "12, ночей", "14, ночей",
            "21, ночь", "22, ночи", "24, ночи", "25, ночей", "31, ночь"})
    void monthlyCountsUseTheCorrectNightWordAndHideZeroStates(int count, String word) {
        var month = YearMonth.of(2026, 10);
        var entries = new ArrayList<SleepEntry>();
        var answers = new SleepAnswers(8, SleepDuration.selected(SleepDurationRange.EIGHT_TO_NINE), 0,
                Set.of(BedtimeState.RELAXED), null, 7, null);
        for (int day = 1; day <= count; day++) {
            entries.add(new SleepEntry(42, month.atDay(day), "Europe/Moscow", answers));
        }

        var screen = view.render(new SurveyResult.Statistics(MonthlyStatistics.calculate(period(month, entries, null))));

        assertThat(screen.text()).contains("8–9ч — <b>" + count + " " + word + "</b>",
                "Расслабленное — <b>" + count + " " + word + "</b>")
                .doesNotContain("Стресс —", "Другое", "0 ночей");
    }

    @Test
    void emptyStatisticsDoNotDisplayInventedAverageScores() {
        var result = new SurveyResult.Statistics(MonthlyStatistics.calculate(period(YearMonth.from(today), List.of(), null)));

        assertThat(view.render(result).text()).contains("пока нет завершённых записей").doesNotContain("/10", "NaN");
    }

    @Test
    void statisticsListDistinctCustomStatesWithoutCountsAlongsideThePresetStates() {
        var first = entry(today, SleepDuration.selected(SleepDurationRange.SEVEN_TO_EIGHT));
        var second = new SleepEntry(42, today.minusDays(1), "Europe/Moscow",
                new SleepAnswers(8, SleepDuration.selected(SleepDurationRange.SEVEN_TO_EIGHT), 0,
                        java.util.Set.of(), null, 8, null).withOtherBedtimeState("Предвкушение"));
        var third = new SleepEntry(42, today.minusDays(2), "Europe/Moscow",
                new SleepAnswers(8, SleepDuration.selected(SleepDurationRange.SEVEN_TO_EIGHT), 0,
                        java.util.Set.of(BedtimeState.ANXIOUS), null, 8, null).withOtherBedtimeState("Вдохновение"));
        var duplicate = new SleepEntry(42, today.minusDays(3), "Europe/Moscow", second.answers());
        var stats = MonthlyStatistics.calculate(period(YearMonth.from(today), List.of(first, second, third, duplicate), null));

        var text = view.render(new SurveyResult.Statistics(stats)).text();

        assertThat(stats.otherStates()).containsExactly("Предвкушение", "Вдохновение");
        assertThat(text).contains("\nДругое: Предвкушение, Вдохновение", "Тревога — <b>2 ночи</b>");
        assertThat(text).doesNotContain("Другое —", "Предвкушение —", "Вдохновение —", "\n\nДругое:", "<b>Другое:", "\n• ");
        assertThat(text.indexOf("Предвкушение")).isEqualTo(text.lastIndexOf("Предвкушение"));
        var customOnly = MonthlyStatistics.calculate(period(YearMonth.from(today), List.of(second), null));
        var customText = view.render(new SurveyResult.Statistics(customOnly)).text();
        assertThat(customText).contains("\nДругое: Предвкушение").doesNotContain("0 ночей", "Другое —");
        for (BedtimeState state : BedtimeState.values()) {
            assertThat(customText).doesNotContain(state.label() + " —");
        }
    }

    @Test
    void longCustomStateListsArePagedWithoutLosingTextAndEscapeHtmlOnEveryPage() throws Exception {
        var month = YearMonth.of(2026, 10);
        var entries = new ArrayList<SleepEntry>();
        var expected = new ArrayList<String>();
        for (int day = 1; day <= 31; day++) {
            String value = day + ": <b>не разметка</b> & ";
            value += "&".repeat(200 - value.length());
            expected.add(value);
            var original = entry(month.atDay(day), SleepDuration.legacy(day * 45));
            entries.add(new SleepEntry(42, original.entryDate(), original.timeZone(), original.answers().withOtherBedtimeState(value)));
        }
        var stats = MonthlyStatistics.calculate(period(month, entries, null));
        var actual = new ArrayList<String>();
        for (int page = 0; page < 4; page++) {
            var screen = view.render(new SurveyResult.Statistics(stats, page));
            String visible = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(new org.xml.sax.InputSource(new java.io.StringReader("<message>" + screen.text() + "</message>")))
                    .getDocumentElement().getTextContent();
            assertThat(visible.length()).isLessThanOrEqualTo(4096);
            assertThat(screen.text()).contains("&lt;b&gt;не разметка&lt;/b&gt; &amp;");
            actual.addAll(expected.stream().filter(visible::contains).toList());
            screen.keyboard().validate();
            assertThat(buttons(screen).stream().map(InlineKeyboardButton::getCallbackData))
                    .contains("c:2026-10", "t:2026-09", "t:2026-11");
            if (page > 0) {
                assertThat(buttons(screen).stream().map(InlineKeyboardButton::getCallbackData)).contains("t:2026-10:" + (page - 1));
            }
            if (page < 3) {
                assertThat(buttons(screen).stream().map(InlineKeyboardButton::getCallbackData)).contains("t:2026-10:" + (page + 1));
            }
        }
        assertThat(actual).containsExactlyElementsOf(expected);
        assertThat(view.render(new SurveyResult.Statistics(stats, 99)).text())
                .isEqualTo(view.render(new SurveyResult.Statistics(stats, 3)).text());
        assertThat(view.render(new SurveyResult.Statistics(stats, -1)).text())
                .isEqualTo(view.render(new SurveyResult.Statistics(stats, 0)).text());
    }

    @Test
    void callbackParserRejectsInvalidDatesAndNonCanonicalPayloads() {
        for (String data : new String[]{"day:2026-02-30", "c:2026-13", "add:0000-01-01", "t:+10000-01",
                "day:2026-11-01:42", "c:2026-11:extra", "t:2026-11:-1", "t:2026-11:01",
                "t:2026-11:100", "t:2026-11:one", "t:2026-11:1:extra", "t:2026-13:1",
                "wc:2026-13", "wt:0000-11", "wc:2026-11:extra", "wt:2026-11:0", "a".repeat(65)}) {
            assertThat(DiaryCallback.parse(data)).isEmpty();
        }
        assertThat(DiaryCallback.parse("day:2024-02-29")).isPresent();
        assertThat(DiaryCallback.parse("t:2026-11:2").orElseThrow().page()).isEqualTo(2);
        assertThat(DiaryCallback.parse("t:2026-11").orElseThrow().page()).isZero();
        assertThat(DiaryCallback.parse("c:2026-11").orElseThrow().newMessage()).isFalse();
        assertThat(DiaryCallback.parse("t:2026-11").orElseThrow().newMessage()).isFalse();
        assertThat(DiaryCallback.parse("wc:2026-11").orElseThrow().newMessage()).isTrue();
        assertThat(DiaryCallback.parse("wt:2026-11").orElseThrow().newMessage()).isTrue();
    }

    @Test
    void fivePlusAwakeningsAreShownAsALowerBoundWithoutInventingAnExactAverage() {
        var answers = new SleepAnswers(8, SleepDuration.selected(SleepDurationRange.SIX_TO_NINE), 0,
                java.util.Set.of(BedtimeState.RELAXED), null, null, null);
        var entries = List.of(new SleepEntry(42, today, "Europe/Moscow", answers.withAwakeningsAtLeastFive()),
                new SleepEntry(42, today.minusDays(1), "Europe/Moscow", answers.withAwakenings(1)),
                new SleepEntry(42, today.minusDays(2), "Europe/Moscow", answers.withAwakenings(1)),
                new SleepEntry(42, today.minusDays(3), "Europe/Moscow", answers.withAwakenings(2)));
        var stats = MonthlyStatistics.calculate(period(YearMonth.from(today), entries, null));

        var text = view.render(new SurveyResult.Statistics(stats)).text();

        assertThat(stats.awakeningsAverageIsLowerBound()).isTrue();
        assertThat(stats.averageAwakenings()).isEqualTo(2.25);
        assertThat(stats.averageRest()).isNull();
        assertThat(text).contains("Среднее число пробуждений: <b>≥ 2.2</b>", "Для ответов «5+» использована нижняя граница.")
                .doesNotContain("ощущение отдыха", "Незавершённых записей");
        var card = view.render(new SurveyResult.Saved(entries.getFirst(), false));
        assertThat(card.text()).contains("Ночные пробуждения: <b>5+</b>").doesNotContain("Ощущение отдыха утром");
    }

    private List<InlineKeyboardButton> buttons(SurveyView.Screen screen) {
        return screen.keyboard().getKeyboard().stream().flatMap(java.util.Collection::stream).toList();
    }

    private DiaryMonth period(YearMonth month, List<SleepEntry> entries, SurveySession draft) {
        return new DiaryMonth(month, today, month.atDay(1), "Europe/Moscow", entries, draft);
    }

    private SleepEntry entry(LocalDate date, SleepDuration duration) {
        return new SleepEntry(42, date, "Europe/Moscow", new SleepAnswers(8, duration, 0,
                EnumSet.allOf(BedtimeState.class), "a".repeat(1000), 7, "b".repeat(1000)));
    }
}
