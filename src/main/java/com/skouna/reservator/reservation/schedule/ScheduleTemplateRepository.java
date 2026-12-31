package com.skouna.reservator.reservation.schedule;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface ScheduleTemplateRepository
        extends JpaRepository<ScheduleTemplateEntity, UUID> {

    Optional<ScheduleTemplateEntity> findByIdAndOrganizationId(
            UUID id,
            UUID organizationId);
}
