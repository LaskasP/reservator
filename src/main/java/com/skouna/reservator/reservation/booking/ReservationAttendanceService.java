package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.exception.ConflictException;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.reservation.audit.AuditService;
import com.skouna.reservator.reservation.idempotency.IdempotencyService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.UUID;

@Service
public class ReservationAttendanceService {

    private final OrganizationService organizations;
    private final BookableResourceService resources;
    private final ReservationRepository reservations;
    private final IdempotencyService retries;
    private final AuditService audit;
    private final Clock clock;

    ReservationAttendanceService(
            OrganizationService organizations,
            BookableResourceService resources,
            ReservationRepository reservations,
            IdempotencyService retries,
            AuditService audit,
            Clock clock) {
        this.organizations = organizations;
        this.resources = resources;
        this.reservations = reservations;
        this.retries = retries;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public ReservationView record(RecordAttendanceCommand command) {
        organizations.requireStaff(command.organizationId(), command.actorId());
        var reservation = reservations.scope(command.organizationId(), command.reservationId());
        validate(command);
        var identity = new IdempotencyService.CommandIdentity(
                command.actorId(), command.organizationId(), "RECORD_ATTENDANCE", command.idempotencyKey());
        var fingerprint = IdempotencyService.fingerprint(
                reservation.id().toString(), command.attendance(), command.reasonCode(), command.note());
        return retries.execute(identity, fingerprint, ReservationView.class, () -> update(reservation, command));
    }

    private void validate(RecordAttendanceCommand command) {
        if (!"ATTENDED".equals(command.attendance()) && !"NO_SHOW".equals(command.attendance())) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/attendance", "Choose ATTENDED or NO_SHOW.");
        }
        if (command.reasonCode() != null
                && !"RECORDED_IN_ERROR".equals(command.reasonCode())
                && !"NEW_INFORMATION".equals(command.reasonCode())) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/reasonCode", "Choose a supported correction reason.");
        }
        if (command.note() != null && command.note().length() > 1000) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/note", "Limit the note to 1000 characters.");
        }
    }

    private ReservationView update(ReservationRepository.Scope reservation, RecordAttendanceCommand command) {
        resources.lock(reservation.organizationId(), reservation.venueId(), reservation.resourceId());
        var locked = reservations.getUnderResourceLock(reservation.organizationId(), reservation.id());
        var current = locked.snapshot();
        if (!"CONFIRMED".equals(current.status()) || clock.instant().isBefore(current.endsAt().toInstant())) {
            throw new ConflictException(ErrorCode.INVALID_RESERVATION_STATE,
                    "Attendance can be recorded once a confirmed reservation ends.");
        }
        if (current.attendance().equals(command.attendance())) {
            return current.view();
        }
        var correction = !"UNRECORDED".equals(current.attendance());
        if (correction && command.reasonCode() == null) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/reasonCode", "A correction requires a reason code.");
        }

        var updated = reservations.updateAttendance(locked, command.attendance());
        var action = correction ? "RESERVATION_ATTENDANCE_CORRECTED" : "RESERVATION_ATTENDANCE_RECORDED";
        audit.record(new AuditService.RecordAuditCommand(
                command.actorId(), current.organizationId(), action, "RESERVATION", current.id(), command.correlationId(),
                "before=" + current.attendance() + ";after=" + updated.attendance() + ";reasonCode=" + command.reasonCode(),
                command.note()));
        return updated.view();
    }

    public record RecordAttendanceCommand(
            UUID organizationId, UUID actorId, UUID reservationId, UUID idempotencyKey, String correlationId,
            String attendance, String reasonCode, String note) {
    }
}

