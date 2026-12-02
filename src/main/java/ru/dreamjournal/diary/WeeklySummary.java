package ru.dreamjournal.diary;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public record WeeklySummary(LocalDate start, LocalDate end, List<SleepEntry> entries) {

    public WeeklySummary {
        entries = List.copyOf(entries);
    }

    public double averageQuality() {
        return entries.stream().mapToInt(entry -> entry.answers().quality()).average().orElse(0);
    }

    public long uninterruptedNights() {
        return entries.stream().filter(entry -> entry.answers().awakenings() == 0).count();
    }

    public Optional<BestNight> bestNight() {
        if (entries.isEmpty()) {
            return Optional.empty();
        }
        int quality = entries.stream().mapToInt(entry -> entry.answers().quality()).max().orElseThrow();
        var highest = entries.stream().filter(entry -> entry.answers().quality() == quality).toList();
        var fewestExact = highest.stream().filter(entry -> !entry.answers().awakeningsAtLeast())
                .mapToInt(entry -> entry.answers().awakenings()).min();
        // 5+ is a lower bound: it cannot be ranked against an exact historical 6–10.
        var candidates = highest.stream().filter(entry -> entry.answers().awakeningsAtLeast()
                ? fewestExact.isEmpty() || fewestExact.getAsInt() >= 5
                : entry.answers().awakenings() == fewestExact.orElseThrow()).toList();
        boolean uncertain = candidates.size() > 1 && candidates.stream().anyMatch(entry -> entry.answers().awakeningsAtLeast());
        var latest = candidates.stream().max(Comparator.comparing(SleepEntry::entryDate)).orElseThrow();
        return Optional.of(new BestNight(latest, candidates.size() > 1, uncertain));
    }

    public record BestNight(SleepEntry entry, boolean tied, boolean uncertainAwakenings) { }
}
