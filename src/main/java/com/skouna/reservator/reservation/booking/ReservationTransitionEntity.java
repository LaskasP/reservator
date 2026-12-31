package com.skouna.reservator.reservation.booking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "reservation_transition")
@Immutable
class ReservationTransitionEntity {

    @Id
    private UUID id;
    @Column(nullable = false)
    private UUID organizationId;
    @Column(nullable = false)
    private UUID reservationId;
    @Column(length = 32)
    private String fromStatus;
    @Column(nullable = false, length = 32)
    private String toStatus;
    @Column(length = 64)
    private String reasonCode;
    @Column(length = 1_000)
    private String note;
    private UUID changedBy;
    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    @Column(nullable = false)
    private OffsetDateTime changedAt;
    @Column(nullable = false, length = 128)
    private String correlationId;

    protected ReservationTransitionEntity() {
    }

    ReservationTransitionEntity(Reservation reservation, String fromStatus, String toStatus, String reasonCode,
                                String note, UUID changedBy, OffsetDateTime changedAt, String correlationId) {
        this.id = UUID.randomUUID();
        this.organizationId = reservation.organizationId();
        this.reservationId = reservation.id();
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.reasonCode = reasonCode;
        this.note = note;
        this.changedBy = changedBy;
        this.changedAt = changedAt;
        this.correlationId = correlationId;
    }
}
