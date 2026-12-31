package com.skouna.reservator.reservation.venue;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.exception.ConflictException;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.ResourceNotFoundException;
import com.skouna.reservator.exception.UnprocessableEntityException;
import com.skouna.reservator.reservation.audit.AuditService;
import com.skouna.reservator.reservation.booking.BookingCalendar;
import com.skouna.reservator.reservation.idempotency.IdempotencyService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class VenueCommandService {

    private final OrganizationService organizationService;
    private final VenueService venueService;
    private final BookableResourceService resources;
    private final IdempotencyService idempotencyService;
    private final AuditService auditService;
    private final BookingCalendar bookingCalendar;
    private final Clock clock;

    VenueCommandService(
            OrganizationService organizationService,
            VenueService venueService,
            BookableResourceService resources,
            IdempotencyService idempotencyService,
            AuditService auditService,
            BookingCalendar bookingCalendar,
            Clock clock) {
        this.organizationService = organizationService;
        this.venueService = venueService;
        this.resources = resources;
        this.idempotencyService = idempotencyService;
        this.auditService = auditService;
        this.bookingCalendar = bookingCalendar;
        this.clock = clock;
    }

    @Transactional
    public VenueService.VenueResult create(CreateVenueCommand command) {
        organizationService.lockForAdminOperation(
                new OrganizationService.AdminOperationCommand(
                        command.organizationId(),
                        command.actorUserId()));
        validate(command);
        var fingerprint = fingerprint(command);
        var identity = new IdempotencyService.CommandIdentity(
                command.actorUserId(),
                command.organizationId(),
                "CREATE_VENUE",
                command.idempotencyKey());
        var existingResultId = idempotencyService.findResult(identity, fingerprint);
        if (existingResultId.isPresent()) {
            var address = command.address();
            return new VenueService.VenueResult(
                    existingResultId.orElseThrow(), command.organizationId(), command.name(),
                    new VenueService.AddressResult(address.line1(), address.line2(), address.city(),
                            address.region(), address.postalCode(), address.countryCode()),
                    command.latitude(), command.longitude(), command.timeZone(), command.active());
        }

        var result = venueService.create(new VenueService.CreateVenueCommand(
                command.organizationId(),
                command.name(),
                new VenueService.AddressCommand(
                        command.address().line1(),
                        command.address().line2(),
                        command.address().city(),
                        command.address().region(),
                        command.address().postalCode(),
                        command.address().countryCode()),
                command.latitude(),
                command.longitude(),
                command.timeZone(),
                command.active()));
        idempotencyService.recordResult(identity, fingerprint, result.id());
        auditService.record(new AuditService.RecordAuditCommand(
                command.actorUserId(),
                command.organizationId(),
                "VENUE_CREATED",
                "VENUE",
                result.id(),
                command.correlationId(),
                "before=null;after={name=" + command.name()
                        + ",active=" + command.active() + "}"));
        return result;
    }

    @Transactional(readOnly = true)
    public VenueService.VenueResult get(GetVenueQuery query) {
        requireAdmin(query.organizationId(), query.actorUserId());
        return venueService.get(query.organizationId(), query.venueId());
    }

    @Transactional
    public VenueService.VenueResult setActive(SetActiveCommand command) {
        organizationService.lockForAdminOperation(new OrganizationService.AdminOperationCommand(
                command.organizationId(), command.actorUserId()));
        if (command.active() == null) {
            throw new UnprocessableEntityException(
                    ErrorCode.VALIDATION_FAILED,
                    "One or more request fields are invalid.",
                    List.of(fieldProblem("/active", "REQUIRED", "Active is required.")));
        }
        var prior = venueService.lock(command.organizationId(), command.venueId());
        if (prior.active() == command.active()) {
            return prior;
        }
        resources.lockAll(command.organizationId(), command.venueId());
        var result = venueService.setActive(command.organizationId(), command.venueId(), command.active());
        auditService.record(new AuditService.RecordAuditCommand(
                command.actorUserId(), command.organizationId(),
                command.active() ? "VENUE_ACTIVATED" : "VENUE_DEACTIVATED",
                "VENUE", command.venueId(), command.correlationId(),
                "before={active=" + prior.active() + "};after={active=" + result.active() + "}"));
        return result;
    }

    public record SetActiveCommand(
            UUID organizationId,
            UUID venueId,
            UUID actorUserId,
            String correlationId,
            Boolean active) {
    }

    @Transactional
    public VenueService.VenueResult correctTimeZone(CorrectTimeZoneCommand command) {
        organizationService.lockForAdminOperation(new OrganizationService.AdminOperationCommand(
                command.organizationId(), command.actorUserId()));
        var errors = new ArrayList<UnprocessableEntityException.FieldProblem>();
        addTimeZoneProblem(errors, command.timeZone());
        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException(
                    ErrorCode.VALIDATION_FAILED, "One or more request fields are invalid.", errors);
        }
        var identity = new IdempotencyService.CommandIdentity(
                command.actorUserId(), command.organizationId(), "CORRECT_VENUE_TIME_ZONE", command.idempotencyKey());
        var fingerprint = IdempotencyService.fingerprint(command.venueId().toString(), command.timeZone());
        return idempotencyService.execute(identity, fingerprint, VenueService.VenueResult.class,
                () -> applyTimeZoneCorrection(command));
    }

    private VenueService.VenueResult applyTimeZoneCorrection(CorrectTimeZoneCommand command) {
        var prior = venueService.lock(command.organizationId(), command.venueId());
        if (prior.active()) {
            throw timeZoneChangeBlocked("Deactivate the venue before correcting its time zone.");
        }
        resources.lockAll(command.organizationId(), command.venueId());
        var now = clock.instant().atOffset(ZoneOffset.UTC);
        if (bookingCalendar.hasFutureActivity(command.organizationId(), command.venueId(), now)) {
            throw timeZoneChangeBlocked("Resolve future reservations and blocks before correcting the time zone.");
        }
        if (prior.timeZone().equals(command.timeZone())) {
            return prior;
        }
        var result = venueService.setTimeZone(command.organizationId(), command.venueId(), command.timeZone());
        auditService.record(new AuditService.RecordAuditCommand(
                command.actorUserId(), command.organizationId(), "VENUE_TIME_ZONE_CORRECTED",
                "VENUE", command.venueId(), command.correlationId(),
                "before={timeZone=" + prior.timeZone() + "};after={timeZone=" + result.timeZone() + "}"));
        return result;
    }

    private ConflictException timeZoneChangeBlocked(String detail) {
        return new ConflictException(ErrorCode.VENUE_TIME_ZONE_CHANGE_BLOCKED, detail);
    }

    private void addTimeZoneProblem(List<UnprocessableEntityException.FieldProblem> errors, String timeZone) {
        if (timeZone == null || !ZoneId.getAvailableZoneIds().contains(timeZone)) {
            errors.add(fieldProblem("/timeZone", "INVALID_TIME_ZONE", "Time zone must be a recognized IANA identifier."));
        }
    }

    public record CorrectTimeZoneCommand(
            UUID organizationId,
            UUID venueId,
            UUID actorUserId,
            UUID idempotencyKey,
            String correlationId,
            String timeZone) {
    }

    private void requireAdmin(UUID organizationId, UUID actorUserId) {
        if (!organizationService.hasAdminMembership(organizationId, actorUserId)) {
            throw new ResourceNotFoundException(
                    ErrorCode.RESOURCE_NOT_FOUND,
                    "Organization not found: " + organizationId);
        }
    }

    private void validate(CreateVenueCommand command) {
        var errors = new ArrayList<UnprocessableEntityException.FieldProblem>();
        required(errors, "/name", command.name());
        if (command.address() == null) {
            errors.add(fieldProblem("/address", "REQUIRED", "Address is required."));
        } else {
            required(errors, "/address/line1", command.address().line1());
            required(errors, "/address/city", command.address().city());
            required(errors, "/address/postalCode", command.address().postalCode());
            required(errors, "/address/countryCode", command.address().countryCode());
            if (command.address().countryCode() != null
                    && !command.address().countryCode().matches("[A-Z]{2}")) {
                errors.add(fieldProblem(
                        "/address/countryCode",
                        "INVALID_COUNTRY_CODE",
                        "Country code must contain two uppercase letters."));
            }
        }
        coordinate(
                errors,
                "/latitude",
                command.latitude(),
                new BigDecimal("-90"),
                new BigDecimal("90"));
        coordinate(
                errors,
                "/longitude",
                command.longitude(),
                new BigDecimal("-180"),
                new BigDecimal("180"));
        addTimeZoneProblem(errors, command.timeZone());
        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException(
                    ErrorCode.VALIDATION_FAILED,
                    "One or more request fields are invalid.",
                    errors);
        }
    }

    private void required(
            List<UnprocessableEntityException.FieldProblem> errors,
            String pointer,
            String value) {
        if (value == null || value.isBlank()) {
            errors.add(fieldProblem(pointer, "REQUIRED", "Value is required."));
        }
    }

    private void coordinate(
            List<UnprocessableEntityException.FieldProblem> errors,
            String pointer,
            BigDecimal value,
            BigDecimal minimum,
            BigDecimal maximum) {
        if (value == null) {
            errors.add(fieldProblem(pointer, "REQUIRED", "Coordinate is required."));
        } else if (value.compareTo(minimum) < 0 || value.compareTo(maximum) > 0) {
            errors.add(fieldProblem(
                    pointer,
                    "OUT_OF_RANGE",
                    "Coordinate is outside the supported range."));
        }
    }

    private UnprocessableEntityException.FieldProblem fieldProblem(
            String pointer,
            String code,
            String detail) {
        return new UnprocessableEntityException.FieldProblem(pointer, code, detail);
    }

    private String fingerprint(CreateVenueCommand command) {
        return IdempotencyService.fingerprint(
                command.name(),
                command.address().line1(),
                command.address().line2(),
                command.address().city(),
                command.address().region(),
                command.address().postalCode(),
                command.address().countryCode(),
                command.latitude().stripTrailingZeros().toPlainString(),
                command.longitude().stripTrailingZeros().toPlainString(),
                command.timeZone(),
                Boolean.toString(command.active()));
    }

    public record CreateVenueCommand(
            UUID organizationId,
            UUID actorUserId,
            UUID idempotencyKey,
            String correlationId,
            String name,
            Address address,
            BigDecimal latitude,
            BigDecimal longitude,
            String timeZone,
            boolean active) {
    }

    public record GetVenueQuery(
            UUID organizationId,
            UUID venueId,
            UUID actorUserId) {
    }

    public record Address(
            String line1,
            String line2,
            String city,
            String region,
            String postalCode,
            String countryCode) {
    }

}
