package com.skouna.reservator.reservation.resource;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface ResourceSportDurationRepository
        extends JpaRepository<ResourceSportDurationEntity, UUID> {

    List<ResourceSportDurationEntity> findByOrganizationIdAndConfigurationIdOrderByDurationMinutesAsc(
            UUID organizationId,
            UUID configurationId);

    void deleteByOrganizationIdAndConfigurationId(
            UUID organizationId,
            UUID configurationId);
}
