package com.skouna.reservator.reservation.schedule;

import com.skouna.reservator.reservation.schedule.ScheduleOverrideService.AvailabilityParameters;
import com.skouna.reservator.reservation.schedule.ScheduleTemplateService.WeeklyWindowResult;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class DatedAvailability {

    private DatedAvailability() {
    }

    static List<WeeklyAvailability.Start> starts(
            LocalDate date,
            AvailabilityParameters parameters,
            List<WeeklyWindowResult> restrictions,
            Map<LocalDate, List<WeeklyWindowResult>> resourceOverrides,
            Map<LocalDate, List<WeeklyWindowResult>> sportOverrides) {
        var resourceWindows = effective(date, parameters.windows(), resourceOverrides, false).orElseThrow();
        if (resourceWindows.isEmpty()) {
            return List.of();
        }
        var sportWindows = effective(date, restrictions, sportOverrides, true);
        if (sportWindows.isPresent() && sportWindows.orElseThrow().isEmpty()) {
            return List.of();
        }
        return WeeklyAvailability.starts(date, parameters.zone(), resourceWindows, sportWindows.orElse(List.of()),
                parameters.intervalMinutes(), parameters.durations(), parameters.bufferMinutes());
    }

    private static Optional<List<WeeklyWindowResult>> effective(
            LocalDate date,
            List<WeeklyWindowResult> recurring,
            Map<LocalDate, List<WeeklyWindowResult>> overrides,
            boolean emptyMeansUnrestricted) {
        var previousDate = date.minusDays(1);
        var nextDate = date.plusDays(1);
        var effective = new ArrayList<WeeklyWindowResult>();
        if (overrides.containsKey(date)) {
            effective.addAll(overrides.get(date));
        } else if (emptyMeansUnrestricted && recurring.isEmpty()) {
            if (!overrides.containsKey(nextDate)) {
                return Optional.empty();
            }
            // Tomorrow's override bounds even an otherwise unrestricted sport crossing midnight.
            effective.add(new WeeklyWindowResult(date.getDayOfWeek(), LocalTime.MIDNIGHT, LocalTime.MAX, 1));
        } else {
            effective.addAll(windowsOn(date, recurring));
            var previousWindows = overrides.getOrDefault(previousDate, windowsOn(previousDate, recurring));
            previousWindows.stream().filter(window -> window.endDayOffset() == 1).forEach(effective::add);
        }

        if (overrides.containsKey(nextDate)) {
            var nextOpeningWindow = overrides.get(nextDate).stream()
                    .filter(window -> window.startTime().equals(LocalTime.MIDNIGHT))
                    .findFirst();
            effective.replaceAll(window -> {
                if (window.dayOfWeek() != date.getDayOfWeek() || window.endDayOffset() != 1) {
                    return window;
                }
                var nextEnd = nextOpeningWindow
                        .filter(openingWindow -> openingWindow.endDayOffset() == 0)
                        .map(WeeklyWindowResult::endTime)
                        .orElse(nextOpeningWindow.isPresent() ? LocalTime.MAX : LocalTime.MIDNIGHT);
                var clippedEnd = nextEnd.isBefore(window.endTime()) ? nextEnd : window.endTime();
                return new WeeklyWindowResult(window.dayOfWeek(), window.startTime(), clippedEnd, 1);
            });
        }
        return Optional.of(List.copyOf(effective));
    }

    private static List<WeeklyWindowResult> windowsOn(LocalDate date, List<WeeklyWindowResult> windows) {
        return windows.stream().filter(window -> window.dayOfWeek() == date.getDayOfWeek()).toList();
    }
}
