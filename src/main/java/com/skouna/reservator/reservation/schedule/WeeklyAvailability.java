package com.skouna.reservator.reservation.schedule;

import com.skouna.reservator.reservation.schedule.ScheduleTemplateService.WeeklyWindowResult;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.zone.ZoneRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class WeeklyAvailability {

    private WeeklyAvailability() {
    }

    public static List<Start> starts(
            LocalDate date,
            ZoneId zone,
            List<WeeklyWindowResult> windows,
            List<WeeklyWindowResult> restrictions,
            int intervalMinutes,
            List<Integer> durations,
            int bufferMinutes) {
        if (intervalMinutes <= 0) {
            throw new IllegalArgumentException("Start interval must be positive.");
        }
        var zoneRules = zone.getRules();
        var dailyRestrictions = windowsForDate(date, restrictions);
        var starts = new HashMap<OffsetDateTime, Set<Integer>>();
        for (var window : windowsForDate(date, windows)) {
            for (var candidate = window.start();
                 candidate.isBefore(window.end()) && !candidate.toLocalDate().isAfter(date);
                 candidate = candidate.plusMinutes(intervalMinutes)) {
                if (!candidate.toLocalDate().equals(date)) {
                    continue;
                }
                for (var offset : zoneRules.getValidOffsets(candidate)) {
                    var start = candidate.atOffset(offset);
                    var resourceClose = window.closing(start, zoneRules);
                    var close = restrictions.isEmpty() ? resourceClose : dailyRestrictions.stream()
                            .filter(restriction -> restriction.contains(start.toLocalDateTime()))
                            .map(restriction -> restriction.closing(start, zoneRules))
                            .map(sportClose -> sportClose.isBefore(resourceClose) ? sportClose : resourceClose)
                            .max(Comparator.naturalOrder())
                            .orElse(start.toInstant());
                    var minutesUntilClose = Duration.between(start.toInstant(), close).toMinutes();
                    var allowed = durations.stream()
                            .filter(duration -> (long) duration + bufferMinutes <= minutesUntilClose)
                            .toList();
                    if (!allowed.isEmpty()) {
                        starts.computeIfAbsent(start, ignored -> new HashSet<>()).addAll(allowed);
                    }
                }
            }
        }
        return starts.entrySet().stream()
                .sorted(Comparator.comparing(entry -> entry.getKey().toInstant()))
                .map(entry -> new Start(entry.getKey(), durations.stream().filter(entry.getValue()::contains).toList()))
                .toList();
    }

    private static List<LocalWindow> windowsForDate(LocalDate date, List<WeeklyWindowResult> windows) {
        var localWindows = new ArrayList<LocalWindow>();
        var previousDate = date.minusDays(1);
        for (var window : windows) {
            if (window.dayOfWeek() == date.getDayOfWeek()) {
                localWindows.add(new LocalWindow(date.atTime(window.startTime()),
                        date.plusDays(window.endDayOffset()).atTime(window.endTime())));
            } else if (window.dayOfWeek() == previousDate.getDayOfWeek() && window.endDayOffset() == 1) {
                localWindows.add(new LocalWindow(previousDate.atTime(window.startTime()), date.atTime(window.endTime())));
            }
        }
        return localWindows;
    }

    private record LocalWindow(LocalDateTime start, LocalDateTime end) {

        private boolean contains(LocalDateTime candidate) {
            return !candidate.isBefore(start) && candidate.isBefore(end);
        }

        private Instant closing(OffsetDateTime candidate, ZoneRules rules) {
            var offset = candidate.getOffset();
            var transition = rules.nextTransition(candidate.toInstant());
            // The window continues across a clock change only while its wall time remains within the window.
            while (transition != null && !transition.getInstant().isAfter(end.toInstant(offset))) {
                var after = transition.getDateTimeAfter();
                if (!contains(after)) {
                    return transition.getInstant();
                }
                offset = transition.getOffsetAfter();
                transition = rules.nextTransition(transition.getInstant());
            }
            return end.toInstant(offset);
        }
    }

    public record Start(OffsetDateTime startsAt, List<Integer> allowedDurationsMinutes) {

        public Start {
            allowedDurationsMinutes = List.copyOf(allowedDurationsMinutes);
        }
    }
}
