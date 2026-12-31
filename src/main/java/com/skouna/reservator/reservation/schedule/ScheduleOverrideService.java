package com.skouna.reservator.reservation.schedule;

import com.skouna.reservator.reservation.schedule.ScheduleTemplateService.WeeklyWindowCommand;
import com.skouna.reservator.reservation.schedule.ScheduleTemplateService.WeeklyWindowResult;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class ScheduleOverrideService {

    private final JdbcTemplate jdbc;

    ScheduleOverrideService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public UUID replace(
            UUID organizationId, UUID resourceId, UUID sportId, LocalDate date, List<Window> windows) {
        ScheduleTemplateService.validateReplacementWindows(windows == null ? null : windows.stream()
                .map(window -> window == null ? null
                        : new WeeklyWindowCommand(date.getDayOfWeek(), window.startTime(), window.endTime(), window.endDayOffset()))
                .toList());
        var existingId = findId(organizationId, resourceId, sportId, date);
        var overrideId = existingId.orElseGet(UUID::randomUUID);
        if (existingId.isEmpty()) {
            jdbc.update("""
                    INSERT INTO schedule_override (id, organization_id, resource_id, sport_id, local_date)
                    VALUES (?, ?, ?, ?, ?)
                    """, overrideId, organizationId, resourceId, sportId, date);
        } else {
            jdbc.update("DELETE FROM schedule_override_window WHERE schedule_override_id = ? AND organization_id = ?", overrideId, organizationId);
        }

        for (var window : windows) {
            jdbc.update("""
                    INSERT INTO schedule_override_window (schedule_override_id, organization_id, start_time, end_time, end_day_offset)
                    VALUES (?, ?, ?, ?, ?)
                    """, overrideId, organizationId, window.startTime(), window.endTime(), window.endDayOffset());
        }
        return overrideId;
    }

    @Transactional(readOnly = true)
    public Optional<UUID> findId(UUID organizationId, UUID resourceId, UUID sportId, LocalDate date) {
        return jdbc.query("""
                SELECT id FROM schedule_override
                WHERE organization_id = ? AND resource_id = ?
                  AND sport_id IS NOT DISTINCT FROM CAST(? AS UUID) AND local_date = ?
                """, (row, index) -> row.getObject("id", UUID.class), organizationId, resourceId, sportId, date)
                .stream().findFirst();
    }

    @Transactional(readOnly = true)
    public List<Window> findWindows(UUID organizationId, UUID resourceId, UUID sportId, LocalDate date) {
        return findId(organizationId, resourceId, sportId, date)
                .map(overrideId -> loadWindows(organizationId, overrideId, date).stream()
                        .map(window -> new Window(window.startTime(), window.endTime(), window.endDayOffset()))
                        .toList())
                .orElseGet(List::of);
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
        var resourceWindows = effective(organizationId, resourceId, null, date, windows, false).orElseThrow();
        if (resourceWindows.isEmpty()) {
            return List.of();
        }
        var sportWindows = sportId == null ? Optional.<List<WeeklyWindowResult>>empty()
                : effective(organizationId, resourceId, sportId, date, restrictions, true);
        if (sportWindows.isPresent() && sportWindows.orElseThrow().isEmpty()) {
            return List.of();
        }
        return WeeklyAvailability.starts(date, zone, resourceWindows, sportWindows.orElse(List.of()),
                intervalMinutes, durations, bufferMinutes);
    }

    private Optional<List<WeeklyWindowResult>> effective(
            UUID organizationId,
            UUID resourceId,
            UUID sportId,
            LocalDate date,
            List<WeeklyWindowResult> recurring,
            boolean emptyMeansUnrestricted) {
        var previousDate = date.minusDays(1);
        var nextDate = date.plusDays(1);
        var overrides = loadNearbyOverrides(organizationId, resourceId, sportId, previousDate, nextDate);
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

    private List<WeeklyWindowResult> windowsOn(LocalDate date, List<WeeklyWindowResult> windows) {
        return windows.stream().filter(window -> window.dayOfWeek() == date.getDayOfWeek()).toList();
    }

    private Map<LocalDate, List<WeeklyWindowResult>> loadNearbyOverrides(
            UUID organizationId, UUID resourceId, UUID sportId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT o.local_date, w.start_time, w.end_time, w.end_day_offset
                FROM schedule_override o
                LEFT JOIN schedule_override_window w
                  ON w.schedule_override_id = o.id AND w.organization_id = o.organization_id
                WHERE o.organization_id = ? AND o.resource_id = ?
                  AND o.sport_id IS NOT DISTINCT FROM CAST(? AS UUID) AND o.local_date BETWEEN ? AND ?
                ORDER BY o.local_date, w.start_time
                """, rows -> {
                    var overrides = new HashMap<LocalDate, List<WeeklyWindowResult>>();
                    while (rows.next()) {
                        var date = rows.getObject("local_date", LocalDate.class);
                        var windows = overrides.computeIfAbsent(date, ignored -> new ArrayList<>());
                        var start = rows.getObject("start_time", LocalTime.class);
                        if (start != null) {
                            windows.add(new WeeklyWindowResult(date.getDayOfWeek(), start,
                                    rows.getObject("end_time", LocalTime.class), rows.getInt("end_day_offset")));
                        }
                    }
                    return overrides;
                }, organizationId, resourceId, sportId, from, to);
    }

    private List<WeeklyWindowResult> loadWindows(UUID organizationId, UUID overrideId, LocalDate date) {
        return jdbc.query("""
                SELECT start_time, end_time, end_day_offset
                FROM schedule_override_window
                WHERE schedule_override_id = ? AND organization_id = ?
                ORDER BY start_time
                """, (row, index) -> new WeeklyWindowResult(
                        date.getDayOfWeek(),
                        row.getObject("start_time", LocalTime.class),
                        row.getObject("end_time", LocalTime.class),
                        row.getInt("end_day_offset")),
                overrideId, organizationId);
    }

    @Schema(description = "A replacement schedule window in venue-local time.")
    public record Window(
            @Schema(description = "Inclusive opening time", example = "23:00:00") LocalTime startTime,
            @Schema(description = "Exclusive closing time", example = "01:00:00") LocalTime endTime,
            @Schema(description = "Use 1 when the window closes the following local day", example = "1") int endDayOffset) {
    }
}
