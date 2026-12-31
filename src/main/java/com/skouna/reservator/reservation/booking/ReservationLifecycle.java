package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.reservation.audit.AuditService;
import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.exception.ConflictException;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.reservation.idempotency.IdempotencyService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

import static com.skouna.reservator.reservation.booking.BookingCommand.invalid;
import static com.skouna.reservator.reservation.booking.ReservationService.correlationId;

@Service
@RequiredArgsConstructor
public class ReservationLifecycle {
    private final ReservationRepository repository;
    private final BookableResourceService resources;
    private final IdempotencyService retries;
    private final Clock clock;
    private final OrganizationService organizations;
    private final AuditService audit;

    @Transactional
    public ReservationView decide(UUID org, UUID actor, UUID id, UUID key, String correlation,
                                  String target, DecisionReason reason) {
        organizations.requireStaff(org, actor);
        var reservation = repository.get(org, id);
        if (!"CONFIRMED".equals(target)) {
            if (reason == null) {
                throw invalid(ErrorCode.VALIDATION_FAILED, "/reasonCode", "A reason is required.");
            }
            reason.validate();
        }
        var identity = new IdempotencyService.CommandIdentity(actor, org, "STAFF_" + target, key);
        var code = reason == null ? null : reason.reasonCode();
        var note = reason == null ? null : reason.note();
        var fingerprint = IdempotencyService.fingerprint(id.toString(), code, note);
        return retries.execute(identity, fingerprint, ReservationView.class, () -> {
            var current = lock(reservation);
            var now = clock.instant().atOffset(ZoneOffset.UTC);
            boolean allowed = switch (target) {
                case "CANCELLED" -> Set.of("HELD", "PENDING_APPROVAL", "CONFIRMED").contains(current.status());
                case "CONFIRMED", "REJECTED" -> "PENDING_APPROVAL".equals(current.status());
                default -> false;
            };
            if (expired(current, now) || !allowed) {
                throw invalidState();
            }
            var trace = correlationId(correlation);
            var outcome = repository.transition(current, target, current.approvalDeadline(),
                    code, note, actor, now, trace);
            audit.record(new AuditService.RecordAuditCommand(actor, org, "RESERVATION_" + target,
                    "RESERVATION", id, trace, "before=" + current.status() + ";after=" + target
                    + ";reason=" + code));
            return outcome.view();
        });
    }

    @Transactional
    public ReservationView complete(UUID actor, UUID id, UUID key, String correlation) {
        return customerCommand(actor, id, key, correlation, "COMPLETE");
    }

    @Transactional
    public ReservationView cancel(UUID actor, UUID id, UUID key, String correlation) {
        return customerCommand(actor, id, key, correlation, "CANCEL");
    }

    private ReservationView customerCommand(UUID actor, UUID id, UUID key, String correlation, String operation) {
        var owned = repository.owned(id, actor);
        var identity = new IdempotencyService.CommandIdentity(actor, owned.organizationId(), operation, key);
        return retries.execute(identity, IdempotencyService.fingerprint(id.toString()), ReservationView.class, () -> {
            var current = lock(owned);
            var now = clock.instant().atOffset(ZoneOffset.UTC);
            if ("EXPIRED".equals(current.status()) || ("HELD".equals(current.status()) && expired(current, now))) {
                throw new ConflictException(ErrorCode.HOLD_EXPIRED, "The hold has expired.");
            }
            if (expired(current, now)) {
                throw invalidState();
            }
            if ("CANCEL".equals(operation)) {
                if (!Set.of("HELD", "PENDING_APPROVAL", "CONFIRMED").contains(current.status())) {
                    throw invalidState();
                }
                if (!current.cancellationDeadline().isAfter(now)) {
                    throw invalid(ErrorCode.CANCELLATION_WINDOW_CLOSED, "/id", "The cancellation deadline has passed.");
                }
                return repository.transition(current, "CANCELLED", current.approvalDeadline(),
                        null, null, actor, now, correlationId(correlation)).view();
            }
            if (!"HELD".equals(current.status())) {
                throw invalidState();
            }
            if ("MANUAL_APPROVAL".equals(current.confirmationMode())) {
                var timeout = now.plusMinutes(current.approvalTimeoutMinutes());
                var latest = current.startsAt().minusSeconds(1);
                var deadline = timeout.isBefore(latest) ? timeout : latest;
                if (!deadline.isAfter(now)) {
                    throw invalidState();
                }
                return repository.transition(current, "PENDING_APPROVAL", deadline,
                        null, null, actor, now, correlationId(correlation)).view();
            }
            return repository.transition(current, "CONFIRMED", null,
                    null, null, actor, now, correlationId(correlation)).view();
        });
    }

    @Transactional(readOnly = true)
    public ReservationView get(UUID actor, UUID id) {
        var owned = repository.owned(id, actor);
        if (expired(owned, clock.instant().atOffset(ZoneOffset.UTC))) {
            return owned.view("HELD".equals(owned.status()) ? "EXPIRED" : "REJECTED");
        }
        return owned.view();
    }

    @Transactional
    public void expire(UUID organizationId, UUID id) {
        expireLocked(lock(repository.get(organizationId, id)));
    }

    private boolean expired(Reservation r, OffsetDateTime now) {
        return "HELD".equals(r.status()) && !r.holdExpiresAt().isAfter(now)
                || "PENDING_APPROVAL".equals(r.status()) && !r.approvalDeadline().isAfter(now);
    }

    private Reservation expireLocked(Reservation current) {
        var now = clock.instant().atOffset(ZoneOffset.UTC);
        if (!expired(current, now)) {
            return current;
        }
        var hold = "HELD".equals(current.status());
        return repository.transition(current, hold ? "EXPIRED" : "REJECTED", current.approvalDeadline(),
                hold ? "HOLD_EXPIRED" : "APPROVAL_TIMEOUT", null, null, now, correlationId(null));
    }

    private Reservation lock(Reservation reservation) {
        resources.lock(reservation.organizationId(), reservation.venueId(), reservation.resourceId());
        return repository.get(reservation.organizationId(), reservation.id());
    }

    private ConflictException invalidState() {
        return new ConflictException(ErrorCode.INVALID_RESERVATION_STATE, "The reservation cannot make this transition.");
    }
}
