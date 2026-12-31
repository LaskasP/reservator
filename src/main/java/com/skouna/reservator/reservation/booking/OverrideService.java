package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.catalog.sport.SportService;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.ResourceNotFoundException;
import com.skouna.reservator.reservation.audit.AuditService;
import com.skouna.reservator.reservation.resource.ResourceSportConfigurationService;
import com.skouna.reservator.reservation.schedule.ScheduleOverrideService;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OverrideService {
    private final OrganizationService organizations;
    private final VenueService venues;
    private final BookableResourceService resources;
    private final SportService sports;
    private final ResourceSportConfigurationService configurations;
    private final ScheduleOverrideService schedules;
    private final ReservationRepository reservations;
    private final BookingCalendar calendar;
    private final AuditService audit;
    private final Clock clock;

    @Schema(description = "Complete replacement of one local day's hours.")
    public record Replacement(
            @Schema(description = "Empty closes the day", example = "[{\"startTime\":\"08:00\",\"endTime\":\"12:00\",\"endDayOffset\":0}]")
            List<ScheduleOverrideService.Window> windows) {
        public Replacement {
            windows = windows == null ? null : windows.stream().toList();
        }
    }

    @Schema(description = "Impact of the replacement. Existing reservations remain unchanged.")
    public record Impact(@Schema(description = "Override identifier, absent on preview") UUID id,
                         @Schema(description = "Whether changes were persisted", example = "true") boolean applied,
                         @Schema(description = "Future bookings outside the new hours", example = "[]")
                         List<UUID> impactedReservationIds) {}

    @Transactional
    public Impact replace(UUID org, UUID venue, UUID resource, UUID sport, LocalDate date, Replacement request,
                          boolean preview, UUID actor, String correlation) {
        organizations.lockForAdminOperation(new OrganizationService.AdminOperationCommand(org, actor));
        resources.lock(org, venue, resource);
        var zone = ZoneId.of(venues.get(org, venue).timeZone());
        if (sport != null && configurations.findActive(org, resource, sports.getActive(sport)).isEmpty()) {
            throw new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "Resource sport not found.");
        }
        var previous = schedules.findId(org, resource, sport, date);
        var before = previous.isEmpty() ? null : schedules.findWindows(org, resource, sport, date);
        var now = clock.instant().atOffset(ZoneOffset.UTC);
        var tomorrow = date.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        var candidates = reservations.active(org, resource, now, date.atStartOfDay(zone).toOffsetDateTime(),
                        date.plusDays(2).atStartOfDay(zone).toOffsetDateTime()).stream()
                .filter(r -> r.blockingEnd().isAfter(now) && (sport == null || sport.equals(r.sportId())))
                // A following-day start can lose overnight coverage, or already be outside hours for unrelated reasons.
                .filter(r -> r.startsAt().isBefore(tomorrow) || fits(r, zone))
                .toList();
        var id = schedules.replace(org, resource, sport, date, request.windows());
        var impacted = candidates.stream()
                .filter(r -> !fits(r, zone))
                .map(Reservation::id).sorted().toList();
        if (preview) {
            // Exercise the same constraints and calculation as apply, without publishing any changes.
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return new Impact(null, false, impacted);
        }
        var after = schedules.findWindows(org, resource, sport, date);
        if (!after.equals(before)) {
            audit.record(new AuditService.RecordAuditCommand(actor, org, "SCHEDULE_OVERRIDE_REPLACED",
                    "SCHEDULE_OVERRIDE", id, ReservationService.correlationId(correlation),
                    "date=" + date + ";before=" + before + ";after=" + after));
        }
        return new Impact(id, true, impacted);
    }

    private boolean fits(Reservation reservation, ZoneId zone) {
        var org = reservation.organizationId();
        var sport = sports.requireExisting(reservation.sportId());
        return configurations.findActive(org, reservation.resourceId(), sport)
                .map(rules -> calendar.fits(rules, reservation, zone)).orElse(false);
    }
}
