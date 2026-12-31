package com.skouna.reservator.reservation.schedule;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface ResourceScheduleAssignmentRepository
        extends JpaRepository<ResourceScheduleAssignmentEntity, UUID> {

    Optional<ResourceScheduleAssignmentEntity> findByResourceIdAndOrganizationId(
            UUID resourceId,
            UUID organizationId);
}
