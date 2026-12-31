package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.reservation.resource.ResourceSportConfigurationService.ResourceSportConfigurationResult;
import com.skouna.reservator.reservation.schedule.ResourceScheduleService;
import com.skouna.reservator.reservation.schedule.ScheduleTemplateService;
import com.skouna.reservator.reservation.schedule.WeeklyAvailability;
import com.skouna.reservator.reservation.schedule.ScheduleOverrideService;
import com.skouna.reservator.reservation.schedule.ScheduleOverrideService.AvailabilityParameters;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BookingCalendar {
    private final ReservationRepository reservations;
    private final ResourceScheduleService schedules;
    private final ScheduleTemplateService templates;
    private final ScheduleOverrideService overrides;

    public List<WeeklyAvailability.Start> candidates(ResourceSportConfigurationResult rules,
                                                      UUID sport, LocalDate date, ZoneId zone) {
        return candidates(rules, sport, date, date, zone);
    }

    public List<WeeklyAvailability.Start> candidates(ResourceSportConfigurationResult rules,
                                                     UUID sport, LocalDate from, LocalDate to, ZoneId zone) {
        return starts(rules, sport, from, to, zone, rules.startIntervalMinutes(),
                rules.allowedDurationsMinutes(), rules.postBookingBufferMinutes());
    }

    boolean fits(ResourceSportConfigurationResult rules, Reservation reservation, ZoneId zone) {
        var date = reservation.startsAt().atZoneSameInstant(zone).toLocalDate();
        int minutes = Math.toIntExact(java.time.Duration.between(reservation.startsAt(), reservation.blockingEnd()).toMinutes());
        // Check the original occupied interval, independent of later changes to duration and grid.
        return starts(rules, reservation.sportId(), date, date, zone, 1, List.of(minutes), 0).stream()
                .anyMatch(start -> start.startsAt().isEqual(reservation.startsAt()));
    }

    private List<WeeklyAvailability.Start> starts(ResourceSportConfigurationResult rules,
                                                 UUID sport, LocalDate from, LocalDate to, ZoneId zone,
                                                 int interval, List<Integer> durations, int buffer) {
        var windows = schedules.windows(rules.organizationId(), rules.resourceId());
        List<ScheduleTemplateService.WeeklyWindowResult> restrictions = rules.scheduleTemplateId() == null
                ? List.of() : templates.get(rules.organizationId(), rules.scheduleTemplateId()).windows();
        return overrides.starts(rules.organizationId(), rules.resourceId(), sport, from, to,
                new AvailabilityParameters(zone, windows, restrictions, interval, durations, buffer));
    }

    public boolean hasFutureActivity(UUID organizationId, UUID venueId, OffsetDateTime now) {
        return reservations.hasFutureActivity(organizationId, venueId, now);
    }

    public List<Interval> occupied(UUID organizationId, UUID venueId, UUID resourceId, OffsetDateTime now,
                                   OffsetDateTime start, OffsetDateTime end) {
        var bookings = reservations.active(organizationId, resourceId, now, start, end).stream()
                .map(r -> new Interval(r.startsAt(), r.blockingEnd()));
        return java.util.stream.Stream.concat(bookings,
                reservations.blocks(organizationId, venueId, resourceId, start, end).stream()).toList();
    }

    public record Interval(OffsetDateTime start, OffsetDateTime end) {
        public boolean overlaps(OffsetDateTime from, OffsetDateTime to) {
            return start.isBefore(to) && end.isAfter(from);
        }
    }
}
