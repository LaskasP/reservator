package com.skouna.reservator.reservation.idempotency;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecordEntity, UUID> {

    void deleteByCreatedAtLessThanEqual(Instant cutoff);

    Optional<IdempotencyRecordEntity>
    findByActorUserIdAndOrganizationIdAndOperationAndIdempotencyKey(
            UUID actorUserId,
            UUID organizationId,
            String operation,
            UUID idempotencyKey);
}
