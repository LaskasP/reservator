package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.reservation.audit.AuditService;
import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.catalog.sport.SportService;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.exception.ConflictException;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.ResourceNotFoundException;
import com.skouna.reservator.reservation.idempotency.IdempotencyService;
import com.skouna.reservator.reservation.policy.BookingPolicyService;
import com.skouna.reservator.reservation.resource.ResourceSportConfigurationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import static com.skouna.reservator.reservation.booking.BookingCommand.invalid;

@Service
@RequiredArgsConstructor
public class ReservationService {
    private final BookableResourceService resources;
    private final VenueService venues;
    private final SportService sports;
    private final ResourceSportConfigurationService configurations;
    private final BookingPolicyService policies;
    private final ReservationRepository reservations;
    private final BookingCalendar calendar;
    private final IdempotencyService retries;
    private final Clock clock;
    private final OrganizationService organizations;
    private final AuditService audit;

    @Transactional
    public ReservationView hold(UUID actor, UUID key, String correlation, BookingCommand command) {
        command.validate();
        var scope = resources.resolveScope(command.resourceId());
        var identity = new IdempotencyService.CommandIdentity(actor, scope.organizationId(), "HOLD", key);
        return retries.execute(identity, command.fingerprint(), ReservationView.class,
                () -> create(actor, scope, command, correlationId(correlation), null).view());
    }

    @Transactional
    public StaffBooking direct(UUID org, UUID actor, UUID key, String correlation, DirectBooking request) {
        organizations.requireStaff(org, actor);
        request.validate();
        var option = request.option();
        var scope = resources.resolveScope(option.resourceId());
        if (!org.equals(scope.organizationId())) {
            throw missing();
        }
        var identity = new IdempotencyService.CommandIdentity(actor, org, "DIRECT", key);
        var fingerprint = IdempotencyService.fingerprint(option.fingerprint(), request.reservedForType(), request.reservedForId());
        return retries.execute(identity, fingerprint, StaffBooking.class, () -> {
            if ("USER".equals(request.reservedForType())) {
                organizations.requireRegisteredUser(UUID.fromString(request.reservedForId()));
            }
            var trace = correlationId(correlation);
            var result = create(actor, scope, option, trace, request);
            audit.record(new AuditService.RecordAuditCommand(actor, org, "DIRECT_BOOKING", "RESERVATION",
                    result.id(), trace, "before=null;after=CONFIRMED"));
            return new StaffBooking(result.id(), result.status(), result.reservedForType(), result.reservedForId());
        });
    }

    private Reservation create(UUID actor, BookableResourceService.ResourceScope scope,
                               BookingCommand command, String correlation, DirectBooking direct) {
        var org = scope.organizationId();
        if (direct == null) {
            reservations.lockCustomer(org, actor);
        }
        var resource = resources.lock(org, scope.venueId(), command.resourceId());
        var now = clock.instant().atOffset(ZoneOffset.UTC);
        if (direct == null && reservations.hasHold(org, actor, now)) {
            throw new ConflictException(ErrorCode.HOLD_LIMIT_EXCEEDED, "You already have an active hold here.");
        }
        var venue = venues.findActiveForAvailability(scope.venueId())
                .filter(v -> org.equals(v.organizationId()) && resource.active()).orElseThrow(this::missing);
        var sport = sports.getActive(command.sportId());
        var rules = configurations.findActive(org, resource.id(), sport).orElseThrow(this::missing);
        var policy = policies.find(org).orElseThrow(this::missing);
        var zone = ZoneId.of(venue.timeZone());
        var start = command.startsAt();
        if (start.isBefore(now)) {
            throw invalid(ErrorCode.BOOKING_IN_PAST, "/startsAt", "Choose a future start.");
        }
        if (direct == null && (start.isBefore(now.plusMinutes(policy.minimumNoticeMinutes()))
                || start.toLocalDate().isAfter(now.atZoneSameInstant(zone).toLocalDate().plusDays(policy.maximumAdvanceDays())))) {
            throw invalid(ErrorCode.VALIDATION_FAILED, "/startsAt", "Choose a start within the booking window.");
        }
        if (!rules.allowedDurationsMinutes().contains(command.durationMinutes())) {
            throw invalid(ErrorCode.DURATION_NOT_ALLOWED, "/durationMinutes", "Choose an allowed duration.");
        }
        var option = calendar.candidates(rules, sport.id(), start.toLocalDate(), zone).stream()
                .filter(candidate -> candidate.startsAt().equals(start)).findFirst()
                .orElseThrow(() -> invalid(ErrorCode.START_NOT_ALIGNED, "/startsAt", "Choose an advertised start and offset."));
        if (!option.allowedDurationsMinutes().contains(command.durationMinutes())) {
            throw invalid(ErrorCode.OUTSIDE_OPERATING_HOURS, "/durationMinutes", "The interval exceeds opening hours.");
        }
        var end = start.plusMinutes(command.durationMinutes());
        var blockingEnd = end.plusMinutes(rules.postBookingBufferMinutes());
        if (!calendar.occupied(org, scope.venueId(), resource.id(), now, start, blockingEnd).isEmpty()) {
            throw new ConflictException(ErrorCode.SLOT_UNAVAILABLE, "This time is no longer available.");
        }
        var reservation = new Reservation(UUID.randomUUID(), org, scope.venueId(), resource.id(), sport.id(),
                direct == null ? "USER" : direct.reservedForType(),
                direct == null ? actor.toString() : direct.reservedForId(),
                actor, start, end, blockingEnd, venue.timeZone(), direct == null ? "HELD" : "CONFIRMED",
                policy.confirmationMode(), direct == null ? now.plusMinutes(policy.holdTtlMinutes()) : null,
                start.minusMinutes(policy.cancellationCutoffMinutes()), policy.approvalTimeoutMinutes(),
                null, "UNRECORDED");
        reservations.insert(reservation, now, correlation);
        return reservation;
    }

    private ResourceNotFoundException missing() {
        return new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "Resource not found.");
    }

    static String correlationId(String requested) {
        return requested == null || requested.isBlank() ? UUID.randomUUID().toString() : requested;
    }
}
