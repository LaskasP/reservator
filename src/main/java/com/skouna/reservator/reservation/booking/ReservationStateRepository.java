package com.skouna.reservator.reservation.booking;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface ReservationStateRepository extends Repository<ReservationEntity, UUID> {

    String OWNED = """
            WHERE r.id = :id AND r.reservedForType = 'USER' AND r.reservedForId = :owner
            """;
    String SCOPED = """
            WHERE r.organizationId = :organizationId AND r.id = :id
            """;
    String RESERVATION_SNAPSHOT = """
            SELECT NEW com.skouna.reservator.reservation.booking.Reservation(
                r.id, r.organizationId, r.venueId, r.resourceId, r.sportId, r.reservedForType, r.reservedForId,
                r.createdByUserId, r.startsAt, r.endsAt, r.blockingEnd, r.zoneId, r.status, r.confirmationMode,
                r.holdExpiresAt, r.cancellationDeadline, r.approvalTimeoutMinutes, r.approvalDeadline, r.attendance)
            FROM ReservationEntity r
            """;
    String RESERVATION_SCOPE = """
            SELECT NEW com.skouna.reservator.reservation.booking.ReservationRepository$Scope(
                r.id, r.organizationId, r.venueId, r.resourceId)
            FROM ReservationEntity r
            """;

    Optional<ReservationEntity> findByOrganizationIdAndId(UUID organizationId, UUID id);

    @Query(RESERVATION_SCOPE + OWNED)
    Optional<ReservationRepository.Scope> findOwnedScope(@Param("id") UUID id, @Param("owner") String owner);

    @Query(RESERVATION_SCOPE + SCOPED)
    Optional<ReservationRepository.Scope> findScope(@Param("organizationId") UUID organizationId, @Param("id") UUID id);

    @Query(RESERVATION_SNAPSHOT + OWNED)
    Optional<Reservation> findOwnedSnapshot(@Param("id") UUID id, @Param("owner") String owner);

    @Query(RESERVATION_SNAPSHOT + SCOPED)
    Optional<Reservation> findSnapshot(@Param("organizationId") UUID organizationId, @Param("id") UUID id);

    @Query("""
            SELECT NEW com.skouna.reservator.reservation.booking.ReservationRepository$Due(r.organizationId, r.id)
            FROM ReservationEntity r
            WHERE (r.status = 'HELD' AND r.holdExpiresAt <= :now)
               OR (r.status = 'PENDING_APPROVAL' AND r.approvalDeadline <= :now)
            ORDER BY r.id
            """)
    List<ReservationRepository.Due> findOverdue(@Param("now") OffsetDateTime now, Pageable page);
}
