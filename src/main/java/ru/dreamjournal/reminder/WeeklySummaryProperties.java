package ru.dreamjournal.reminder;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.DayOfWeek;
import java.time.LocalTime;

@ConfigurationProperties("weekly-summary")
public record WeeklySummaryProperties(@DefaultValue("SUNDAY") DayOfWeek day,
                                      @DefaultValue("20:00") LocalTime time) {
}
