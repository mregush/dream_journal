package ru.dreamjournal.telegram;

import ru.dreamjournal.diary.WeeklySummary;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Locale;

final class WeeklySummaryView {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private WeeklySummaryView() { }

    static String text(WeeklySummary summary) {
        String header = "📊 Давайте посмотрим, как прошла неделя (" + summary.start().format(DATE)
                + "–" + summary.end().format(DATE) + ").";
        if (summary.entries().isEmpty()) {
            return header + "\n\nЗа эту неделю пока нет сохранённых записей. Записать, как тебе спалось, можно через /diary.";
        }
        int count = summary.entries().size();
        String average = BigDecimal.valueOf(summary.averageQuality()).setScale(1, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString();
        long uninterrupted = summary.uninterruptedNights();
        String nights = uninterrupted == 0 ? "Ночей без пробуждений не было."
                : uninterrupted == 1 ? "Одна ночь прошла без пробуждений."
                : uninterrupted + " " + plural(uninterrupted, "ночь", "ночи", "ночей") + " прошли без пробуждений.";
        var best = summary.bestNight().orElseThrow();
        String bestText = best.uncertainAwakenings() ? "Одна из ночей с высшей оценкой — "
                : best.tied() ? "Одна из лучших ночей — " : "Лучший сон — ";
        String text = header + "\n\n"
                + "За неделю — " + count + " " + plural(count, "запись", "записи", "записей") + ".\n"
                + "Средняя оценка сна — <b>" + average + "/10</b>.\n" + nights
                + "\n\n" + bestText + weekday(best.entry().entryDate())
                + " (" + best.entry().entryDate().format(DATE) + "): <b>" + best.entry().answers().quality()
                + "/10</b>, пробуждений: " + best.entry().answers().awakeningsLabel() + ".";
        var answers = best.entry().answers();
        var activities = new ArrayList<String>();
        answers.activityChoices().forEach(choice -> activities.add(choice.label().toLowerCase(Locale.forLanguageTag("ru"))));
        if (answers.activities() != null && !answers.activities().isBlank()) {
            activities.add(answers.activities().strip());
        }
        if (!activities.isEmpty()) {
            text += "\nПеред сном: " + TelegramHtml.escape(String.join(", ", activities));
        }
        if (best.uncertainAwakenings()) {
            text += "\n<i>При ответе «5+» точное число пробуждений неизвестно, поэтому сравнить эти ночи по нему нельзя.</i>";
        }
        return text;
    }

    private static String weekday(LocalDate date) {
        return switch (date.getDayOfWeek()) {
            case MONDAY -> "в понедельник";
            case TUESDAY -> "во вторник";
            case WEDNESDAY -> "в среду";
            case THURSDAY -> "в четверг";
            case FRIDAY -> "в пятницу";
            case SATURDAY -> "в субботу";
            case SUNDAY -> "в воскресенье";
        };
    }

    private static String plural(long count, String one, String few, String many) {
        long mod100 = count % 100;
        return mod100 >= 11 && mod100 <= 14 ? many : switch ((int) (count % 10)) {
            case 1 -> one;
            case 2, 3, 4 -> few;
            default -> many;
        };
    }
}
