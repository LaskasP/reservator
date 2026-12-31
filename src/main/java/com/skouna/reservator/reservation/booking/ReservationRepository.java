package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.ResourceNotFoundException;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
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

    private static final String ACTIVE = """
            (status = 'CONFIRMED' OR (status = 'HELD' AND hold_expires_at > :now)
            OR (status = 'PENDING_APPROVAL' AND approval_deadline > :now))
            """;

    private final JdbcClient jdbc;
    private final JdbcTemplate template;
    private final EntityManager entities;
    private final ReservationStateRepository states;

    void lockCustomer(UUID organizationId, UUID customer) {
        // A missing guard cannot be locked. Install it without aborting a competing PostgreSQL transaction.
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

    record Due(UUID organizationId, UUID id) {}

    List<Due> overdue(OffsetDateTime now) {
        return states.findOverdue(now, PageRequest.of(0, 100));
    }

    Reservation updateAttendance(LockedReservation locked, String outcome) {
        var entity = locked.entity;
        entity.recordAttendance(outcome);
        entities.flush();
        return entity.snapshot();
    }

    record Scope(UUID id, UUID organizationId, UUID venueId, UUID resourceId) {}

    static final class LockedReservation {

        private final ReservationEntity entity;

        private LockedReservation(ReservationEntity entity) {
            this.entity = entity;
        }

        Reservation snapshot() {
            return entity.snapshot();
        }
    }

    Scope ownedScope(UUID id, UUID customer) {
        return states.findOwnedScope(id, customer.toString()).orElseThrow(this::missing);
    }

    Scope scope(UUID organizationId, UUID id) {
        return states.findScope(organizationId, id).orElseThrow(this::missing);
    }

    Reservation owned(UUID id, UUID customer) {
        return states.findOwnedSnapshot(id, customer.toString()).orElseThrow(this::missing);
    }

    LockedReservation getUnderResourceLock(UUID organizationId, UUID id) {
        // Only insert and this post-lock path put reservation state in the persistence context.
        // Scope and customer reads are projections, so they cannot cache state before a resource lock.
        return new LockedReservation(states.findByOrganizationIdAndId(organizationId, id).orElseThrow(this::missing));
    }

    private ResourceNotFoundException missing() {
        return new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "Reservation not found.");
    }

    Reservation transition(LockedReservation locked, String status, OffsetDateTime deadline, String reason, String note,
                           UUID actor, OffsetDateTime now, String correlation) {
        var before = locked.snapshot();
        locked.entity.transition(status, deadline);
        history(before, before.status(), status, reason, note, actor, now, correlation);
        // Retry snapshots must carry database timestamp precision, including a newly computed approval deadline.
        entities.detach(locked.entity);
        return states.findSnapshot(before.organizationId(), before.id()).orElseThrow(this::missing);
    }

    void insert(Reservation r, OffsetDateTime now, String correlation) {
        var entity = new ReservationEntity(r);
        // The booking already assigned its ID. Persist the known-new row explicitly without a merge lookup.
        entities.persist(entity);
        // The history FK needs the reservation row even without a mapped association.
        entities.flush();
        history(r, null, r.status(), null, null, r.createdByUserId(), now, correlation);
        entities.detach(entity);
    }

    private void history(Reservation r, String before, String after, String reason, String note,
                         UUID actor, OffsetDateTime now, String correlation) {
        entities.persist(new ReservationTransitionEntity(r, before, after, reason, note, actor, now, correlation));
        // JDBC occupancy and history readers can run later in the same transaction.
        entities.flush();
    }

    // Keep occupancy on the database range predicate. It applies effective deadlines and buffers
    // across sports with the service's decision time.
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
        // Store the block in one statement alongside the interval queries that consume it in this repository.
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
