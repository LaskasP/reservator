package com.skouna.reservator.reservation.booking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.PartitionKey;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "reservation")
@DynamicUpdate
class ReservationEntity {

    @Id
    private UUID id;
    // Include organization scope in the predicate Hibernate generates for managed updates.
    @PartitionKey
    @Column(nullable = false)
    private UUID organizationId;
    @Column(nullable = false)
    private UUID venueId;
    @Column(nullable = false)
    private UUID resourceId;
    @Column(nullable = false)
    private UUID sportId;
    @Column(nullable = false, length = 10)
    private String reservedForType;
    @Column(nullable = false)
    private String reservedForId;
    @Column(nullable = false)
    private UUID createdByUserId;
    // Bind to the existing zoned columns without normalizing offsets in Java before writing.
    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    @Column(nullable = false)
    private OffsetDateTime startsAt;
    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    @Column(nullable = false)
    private OffsetDateTime endsAt;
    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    @Column(nullable = false)
    private OffsetDateTime blockingEnd;
    @Column(nullable = false, length = 64)
    private String zoneId;
    @Column(nullable = false, length = 32)
    private String status;
    @Column(nullable = false, length = 32)
    private String confirmationMode;
    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    private OffsetDateTime holdExpiresAt;
    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    @Column(nullable = false)
    private OffsetDateTime cancellationDeadline;
    @Column(nullable = false)
    private int approvalTimeoutMinutes;
    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    private OffsetDateTime approvalDeadline;
    @Column(nullable = false, length = 16)
    private String attendance;

    protected ReservationEntity() {
    }

    ReservationEntity(Reservation reservation) {
        id = reservation.id();
        organizationId = reservation.organizationId();
        venueId = reservation.venueId();
        resourceId = reservation.resourceId();
        sportId = reservation.sportId();
        reservedForType = reservation.reservedForType();
        reservedForId = reservation.reservedForId();
        createdByUserId = reservation.createdByUserId();
        startsAt = reservation.startsAt();
        endsAt = reservation.endsAt();
        blockingEnd = reservation.blockingEnd();
        zoneId = reservation.zoneId();
        status = reservation.status();
        confirmationMode = reservation.confirmationMode();
        holdExpiresAt = reservation.holdExpiresAt();
        cancellationDeadline = reservation.cancellationDeadline();
        approvalTimeoutMinutes = reservation.approvalTimeoutMinutes();
        approvalDeadline = reservation.approvalDeadline();
        attendance = reservation.attendance();
    }

    Reservation snapshot() {
        return new Reservation(id, organizationId, venueId, resourceId, sportId, reservedForType, reservedForId,
                createdByUserId, startsAt, endsAt, blockingEnd, zoneId, status, confirmationMode, holdExpiresAt,
                cancellationDeadline, approvalTimeoutMinutes, approvalDeadline, attendance);
    }

    void transition(String status, OffsetDateTime deadline) {
        this.status = status;
        this.approvalDeadline = deadline;
    }

    void recordAttendance(String attendance) {
        this.attendance = attendance;
    }
}
