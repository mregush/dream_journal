package ru.dreamjournal.diary;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.List;

public record MonthlyStatistics(DiaryMonth period, int trackedDays, int draftDays, int missingDays,
                                Double averageQuality, Double averageRest, Double averageAwakenings,
                                int uninterruptedNights, Map<SleepDurationRange, Integer> durationCounts,
                                Map<Integer, Integer> legacyDurationCounts, Map<BedtimeState, Integer> stateCounts,
                                int otherStateNights, boolean awakeningsAverageIsLowerBound) {

    public List<String> otherStates() {
        return period.entries().stream().map(entry -> entry.answers().otherBedtimeState())
                .filter(value -> value != null && !value.isBlank()).distinct().toList();
    }

    public static MonthlyStatistics calculate(DiaryMonth period) {
        int tracked = 0;
        int drafts = 0;
        for (int day = 1; day <= period.month().lengthOfMonth(); day++) {
            var date = period.month().atDay(day);
            if (date.isAfter(period.today())) {
                continue;
            }
            // Backfilled dates count as recorded days, but other dates before registration are not omissions.
            if (!date.isBefore(period.registeredDate()) || period.hasEntry(date)) {
                tracked++;
            }
            if (period.hasDraft(date) && !period.hasEntry(date)) {
                drafts++;
            }
        }
        int quality = 0;
        int rest = 0;
        int restCount = 0;
        boolean awakeningsBound = false;
        int awakenings = 0;
        int uninterrupted = 0;
        int otherStateNights = 0;
        var durations = new EnumMap<SleepDurationRange, Integer>(SleepDurationRange.class);
        var legacy = new TreeMap<Integer, Integer>();
        var states = new EnumMap<BedtimeState, Integer>(BedtimeState.class);
        for (var entry : period.entries()) {
            var answers = entry.answers();
            quality += answers.quality();
            if (answers.morningRest() != null) {
                rest += answers.morningRest();
                restCount++;
            }
            awakenings += answers.awakenings();
            awakeningsBound |= answers.awakeningsAtLeast();
            if (answers.awakenings() == 0) {
                uninterrupted++;
            }
            if (answers.duration().range() != null) {
                durations.merge(answers.duration().range(), 1, Integer::sum);
            } else {
                legacy.merge(answers.duration().exactMinutes(), 1, Integer::sum);
            }
            answers.bedtimeStates().forEach(state -> states.merge(state, 1, Integer::sum));
            if (answers.otherBedtimeState() != null && !answers.otherBedtimeState().isBlank()) {
                otherStateNights++;
            }
        }
        int count = period.entries().size();
        return new MonthlyStatistics(period, tracked, drafts, Math.max(0, tracked - count),
                count == 0 ? null : (double) quality / count,
                restCount == 0 ? null : (double) rest / restCount,
                count == 0 ? null : (double) awakenings / count, uninterrupted,
                Collections.unmodifiableMap(durations), Collections.unmodifiableMap(legacy), Collections.unmodifiableMap(states),
                otherStateNights, awakeningsBound);
    }
}
