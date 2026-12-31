package com.skouna.reservator.reservation.booking;

import lombok.RequiredArgsConstructor;
import com.skouna.reservator.exception.ResourceNotFoundException;
import com.skouna.reservator.exception.ErrorCode;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
class ReservationRepository {
    private final JdbcClient jdbc;
    private final JdbcTemplate template;

    void lockCustomer(UUID organizationId, UUID customer) {
        var postgres = template.execute((ConnectionCallback<Boolean>) connection ->
                "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName()));
        var insert = Boolean.TRUE.equals(postgres)
                ? "INSERT INTO hold_guard (organization_id, customer_id) VALUES (?, ?) ON CONFLICT DO NOTHING"
                : "MERGE INTO hold_guard (organization_id, customer_id) KEY (organization_id, customer_id) VALUES (?, ?)";
        jdbc.sql(insert).params(organizationId, customer).update();
        jdbc.sql("SELECT customer_id FROM hold_guard WHERE organization_id = ? AND customer_id = ? FOR UPDATE")
                .params(organizationId, customer).query(UUID.class).single();
    }

    boolean hasHold(UUID organizationId, UUID customer, OffsetDateTime now) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM reservation WHERE organization_id = ?
                    AND reserved_for_type = 'USER' AND reserved_for_id = ?
                    AND status = 'HELD' AND hold_expires_at > ?)
                """).params(organizationId, customer.toString(), now).query(Boolean.class).single();
    }

    static final String ACTIVE = """
            (status = 'CONFIRMED' OR (status = 'HELD' AND hold_expires_at > :now)
            OR (status = 'PENDING_APPROVAL' AND approval_deadline > :now))
            """;

    record Due(UUID organizationId, UUID id) {}

    List<Due> overdue(OffsetDateTime now) {
        return jdbc.sql("""
                SELECT organization_id, id FROM reservation
                WHERE (status = 'HELD' AND hold_expires_at <= ?)
                   OR (status = 'PENDING_APPROVAL' AND approval_deadline <= ?)
                ORDER BY id LIMIT 100
                """).params(now, now).query(Due.class).list();
    }

    Reservation updateAttendance(Reservation current, String outcome) {
        jdbc.sql("UPDATE reservation SET attendance = ? WHERE organization_id = ? AND id = ?")
                .params(outcome, current.organizationId(), current.id()).update();
        return get(current.organizationId(), current.id());
    }

    Reservation owned(UUID id, UUID customer) {
        return jdbc.sql("SELECT * FROM reservation WHERE id = ? AND reserved_for_type = 'USER' AND reserved_for_id = ?")
                .params(id, customer.toString()).query(Reservation.class).optional().orElseThrow(this::missing);
    }

    Reservation get(UUID organizationId, UUID id) {
        return jdbc.sql("SELECT * FROM reservation WHERE organization_id = ? AND id = ?")
                .params(organizationId, id).query(Reservation.class).optional().orElseThrow(this::missing);
    }

    private ResourceNotFoundException missing() {
        return new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "Reservation not found.");
    }

    Reservation transition(Reservation r, String status, OffsetDateTime deadline, String reason, String note,
                           UUID actor, OffsetDateTime now, String correlation) {
        jdbc.sql("UPDATE reservation SET status = ?, approval_deadline = ? WHERE organization_id = ? AND id = ?")
                .params(status, deadline, r.organizationId(), r.id()).update();
        history(r, r.status(), status, reason, note, actor, now, correlation);
        return get(r.organizationId(), r.id());
    }

    void insert(Reservation r, OffsetDateTime now, String correlation) {
        jdbc.sql("""
                INSERT INTO reservation (id, organization_id, venue_id, resource_id, sport_id,
                    reserved_for_type, reserved_for_id, created_by_user_id, starts_at, ends_at, blocking_end,
                    zone_id, status, confirmation_mode, hold_expires_at, cancellation_deadline,
                    approval_timeout_minutes, approval_deadline, attendance)
                VALUES (:id, :organizationId, :venueId, :resourceId, :sportId, :reservedForType, :reservedForId,
                    :createdByUserId, :startsAt, :endsAt, :blockingEnd, :zoneId, :status, :confirmationMode,
                    :holdExpiresAt, :cancellationDeadline, :approvalTimeoutMinutes, :approvalDeadline, :attendance)
                """).paramSource(r).update();
        history(r, null, r.status(), null, null, r.createdByUserId(), now, correlation);
    }

    private void history(Reservation r, String before, String after, String reason, String note,
                         UUID actor, OffsetDateTime now, String correlation) {
        jdbc.sql("""
                INSERT INTO reservation_transition (id, organization_id, reservation_id, from_status,
                    to_status, reason_code, note, changed_by, changed_at, correlation_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """).params(UUID.randomUUID(), r.organizationId(), r.id(), before, after, reason,
                        note, actor, now, correlation).update();
    }

    List<Reservation> active(UUID organizationId, UUID resourceId, OffsetDateTime now,
                             OffsetDateTime start, OffsetDateTime end) {
        return jdbc.sql("""
                SELECT * FROM reservation WHERE organization_id = :org AND resource_id = :resource
                AND starts_at < :end AND blocking_end > :start AND
                """ + ACTIVE)
                .param("org", organizationId).param("resource", resourceId).param("now", now)
                .param("start", start).param("end", end).query(Reservation.class).list();
    }

    List<UUID> conflicts(UUID org, UUID venue, UUID resource, OffsetDateTime now,
                         OffsetDateTime start, OffsetDateTime end) {
        return jdbc.sql("""
                SELECT id FROM reservation WHERE organization_id = :org AND venue_id = :venue
                AND (CAST(:resource AS UUID) IS NULL OR resource_id = :resource)
                AND starts_at < :end AND blocking_end > :start AND
                """ + ACTIVE + " ORDER BY id")
                .param("org", org).param("venue", venue).param("resource", resource)
                .param("start", start).param("end", end).param("now", now).query(UUID.class).list();
    }

    void block(UUID id, UUID org, UUID venue, UUID resource, BlockService.Request request) {
        jdbc.sql("""
                INSERT INTO booking_block (id, organization_id, venue_id, resource_id, starts_at, ends_at, reason)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """).params(id, org, venue, resource, request.startsAt(), request.endsAt(), request.reason()).update();
    }

    List<BookingCalendar.Interval> blocks(UUID org, UUID venue, UUID resource,
                                         OffsetDateTime start, OffsetDateTime end) {
        return jdbc.sql("""
                SELECT starts_at, ends_at FROM booking_block WHERE organization_id = ? AND venue_id = ?
                AND (resource_id IS NULL OR resource_id = ?) AND starts_at < ? AND ends_at > ?
                """).params(org, venue, resource, end, start)
                .query((row, i) -> new BookingCalendar.Interval(row.getObject(1, OffsetDateTime.class),
                        row.getObject(2, OffsetDateTime.class))).list();
    }

    boolean hasFutureActivity(UUID org, UUID venue, OffsetDateTime now) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM booking_block WHERE organization_id = :org AND venue_id = :venue
                    AND ends_at > :now) OR EXISTS (SELECT 1 FROM reservation
                    WHERE organization_id = :org AND venue_id = :venue AND blocking_end > :now AND
                """ + ACTIVE + ")").param("org", org).param("venue", venue).param("now", now)
                .query(Boolean.class).single();
    }
}
