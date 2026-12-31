package com.skouna.reservator.reservation.audit;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.UUID;

interface AuditEntryRepository extends JpaRepository<AuditEntryEntity, UUID>, JpaSpecificationExecutor<AuditEntryEntity> {

    Optional<AuditEntryEntity>
    findFirstByOrganizationIdAndTargetTypeAndTargetIdOrderByOccurredAtDesc(
            UUID organizationId,
            String targetType,
            UUID targetId);
}
