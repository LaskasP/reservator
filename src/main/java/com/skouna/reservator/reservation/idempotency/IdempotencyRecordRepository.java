package com.skouna.reservator.reservation.idempotency;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecordEntity, UUID> {

    @Modifying(flushAutomatically = true)
    @Query("delete from IdempotencyRecordEntity record where record.createdAt <= :cutoff")
    void deleteExpired(@Param("cutoff") Instant cutoff);

    Optional<IdempotencyStore.StoredResult>
    findByActorUserIdAndOrganizationIdAndOperationAndIdempotencyKey(
            UUID actorUserId,
            UUID organizationId,
            String operation,
            UUID idempotencyKey);
}
