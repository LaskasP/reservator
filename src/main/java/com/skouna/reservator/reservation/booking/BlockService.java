package com.skouna.reservator.reservation.booking;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.exception.ConflictException;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.reservation.audit.AuditService;
import com.skouna.reservator.reservation.idempotency.IdempotencyService;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BlockService {
    private final OrganizationService organizations;
    private final BookableResourceService resources;
    private final VenueService venues;
    private final ReservationRepository repository;
    private final IdempotencyService retries;
    private final AuditService audit;
    private final Clock clock;

    @Schema(description = "Closure interval with explicit offsets. The end is exclusive.")
    public record Request(
            @Schema(description = "Block start", example = "2027-01-11T08:00:00+02:00")
            @JsonFormat(without = JsonFormat.Feature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE) OffsetDateTime startsAt,
            @Schema(description = "Block end", example = "2027-01-11T09:00:00+02:00")
            @JsonFormat(without = JsonFormat.Feature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE) OffsetDateTime endsAt,
            @Schema(description = "Privileged closure reason", example = "Maintenance") String reason) {}

    @Schema(description = "Recorded physical block.")
    public record Result(@Schema(description = "Block identifier") UUID id,
                         @Schema(description = "Affected venue") UUID venueId,
                         @Schema(description = "Null for a venue-wide block") UUID resourceId,
                         @Schema(description = "Inclusive start") java.time.Instant startsAt,
                         @Schema(description = "Exclusive end") java.time.Instant endsAt) {}

    public Result create(UUID org, UUID venue, UUID resource, UUID actor, UUID key, String correlation, Request request) {
        if (resource == null) {
            organizations.requireAdmin(org, actor);
        } else {
            organizations.requireStaff(org, actor);
        }
        if (request.startsAt() == null || request.endsAt() == null || !request.startsAt().isBefore(request.endsAt())
                || request.reason() == null || request.reason().isBlank() || request.reason().length() > 255) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/", "Provide an ordered interval and a reason of 1 to 255 characters.");
        }
        var trace = ReservationService.correlationId(correlation);
        var type = resource == null ? "VENUE_BLOCK" : "RESOURCE_BLOCK";
        var identity = new IdempotencyService.CommandIdentity(actor, org, "CREATE_" + type, key);
        var fingerprint = IdempotencyService.fingerprint(venue.toString(), String.valueOf(resource),
                request.startsAt().toString(), request.endsAt().toString(), request.reason());
        try {
            // The retry claim owns the transaction, including locks, the block and its audit entry.
            return retries.execute(identity, fingerprint, Result.class, () -> {
                if (resource == null) {
                    venues.lock(org, venue);
                    resources.lockAll(org, venue);
                } else {
                    resources.lock(org, venue, resource);
                }
                var now = clock.instant().atOffset(ZoneOffset.UTC);
                var conflicts = repository.conflicts(org, venue, resource, now, request.startsAt(), request.endsAt());
                if (!conflicts.isEmpty()) {
                    throw new ConflictException(ErrorCode.RESOURCE_BLOCK_CONFLICT,
                            "The block overlaps an active reservation.", conflicts);
                }
                var id = UUID.randomUUID();
                repository.block(id, org, venue, resource, request);
                audit.record(new AuditService.RecordAuditCommand(actor, org, type + "_CREATED", type,
                        id, trace, "before=null;after=" + request.startsAt() + "/" + request.endsAt()));
                return new Result(id, venue, resource, request.startsAt().toInstant(), request.endsAt().toInstant());
            });
        } catch (ConflictException failure) {
            if (failure.getErrorCode() == ErrorCode.RESOURCE_BLOCK_CONFLICT) {
                audit.record(new AuditService.RecordAuditCommand(actor, org, type + "_REJECTED", type,
                        resource == null ? venue : resource, trace, "reason=RESOURCE_BLOCK_CONFLICT"));
            }
            throw failure;
        }
    }
}
