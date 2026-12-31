package com.skouna.reservator.reservation.schedule;

import com.skouna.reservator.reservation.schedule.ScheduleTemplateService.WeeklyWindowCommand;
import com.skouna.reservator.reservation.schedule.ScheduleTemplateService.WeeklyWindowResult;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class ScheduleOverrideService {

    private final ScheduleOverrideStore overrides;

    ScheduleOverrideService(ScheduleOverrideStore overrides) {
        this.overrides = overrides;
    }

    @Transactional
    public UUID replace(
            UUID organizationId, UUID resourceId, UUID sportId, LocalDate date, List<Window> windows) {
        ScheduleTemplateService.validateReplacementWindows(windows == null ? null : windows.stream()
                .map(window -> window == null ? null
                        : new WeeklyWindowCommand(date.getDayOfWeek(), window.startTime(), window.endTime(), window.endDayOffset()))
                .toList());
        return overrides.replace(organizationId, resourceId, sportId, date, windows);
    }

    @Transactional(readOnly = true)
    public Optional<UUID> findId(UUID organizationId, UUID resourceId, UUID sportId, LocalDate date) {
        return overrides.findId(organizationId, resourceId, sportId, date);
    }

    @Transactional(readOnly = true)
    public List<Window> findWindows(UUID organizationId, UUID resourceId, UUID sportId, LocalDate date) {
        return overrides.findWindows(organizationId, resourceId, sportId, date);
    }

    @Transactional(readOnly = true)
    public List<WeeklyAvailability.Start> starts(
            UUID organizationId,
            UUID resourceId,
            UUID sportId,
            LocalDate date,
            ZoneId zone,
            List<WeeklyWindowResult> windows,
            List<WeeklyWindowResult> restrictions,
            int intervalMinutes,
            List<Integer> durations,
            int bufferMinutes) {
        return starts(organizationId, resourceId, sportId, date, date,
                new AvailabilityParameters(zone, windows, sportId == null ? List.of() : restrictions,
                        intervalMinutes, durations, bufferMinutes));
    }

    @Transactional(readOnly = true)
    public List<WeeklyAvailability.Start> starts(
            UUID organizationId,
            UUID resourceId,
            UUID sportId,
            LocalDate from,
            LocalDate to,
            AvailabilityParameters parameters) {
        var resourceOverrides = new HashMap<LocalDate, List<WeeklyWindowResult>>();
        var sportOverrides = new HashMap<LocalDate, List<WeeklyWindowResult>>();
        for (var override : overrides.findRange(organizationId, resourceId, sportId, from.minusDays(1), to.plusDays(1))) {
            var date = override.date();
            var target = override.sportId() == null ? resourceOverrides : sportOverrides;
            target.put(date, override.windows().stream()
                    .map(window -> new WeeklyWindowResult(date.getDayOfWeek(),
                            window.startTime(), window.endTime(), window.endDayOffset()))
                    .toList());
        }
        var applicableRestrictions = sportId == null ? List.<WeeklyWindowResult>of() : parameters.restrictions();
        return from.datesUntil(to.plusDays(1))
                .flatMap(date -> DatedAvailability.starts(date, parameters, applicableRestrictions,
                        resourceOverrides, sportOverrides).stream())
                .toList();
    }

    public record AvailabilityParameters(
            ZoneId zone,
            List<WeeklyWindowResult> windows,
            List<WeeklyWindowResult> restrictions,
            int intervalMinutes,
            List<Integer> durations,
            int bufferMinutes) {

        public AvailabilityParameters {
            windows = List.copyOf(windows);
            restrictions = List.copyOf(restrictions);
            durations = List.copyOf(durations);
        }
    }

    @Schema(description = "A replacement schedule window in venue-local time.")
    public record Window(
            @Schema(description = "Inclusive opening time", example = "23:00:00") LocalTime startTime,
            @Schema(description = "Exclusive closing time", example = "01:00:00") LocalTime endTime,
            @Schema(description = "Use 1 when the window closes the following local day", example = "1") int endDayOffset) {
    }
}
