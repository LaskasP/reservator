package com.skouna.reservator.reservation.resource;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface ResourceSportConfigurationRepository
        extends JpaRepository<ResourceSportConfigurationEntity, UUID> {

    Optional<ResourceSportConfigurationEntity> findByOrganizationIdAndResourceIdAndSportId(
            UUID organizationId,
            UUID resourceId,
            UUID sportId);

    boolean existsByOrganizationIdAndResourceIdAndActiveTrue(
            UUID organizationId,
            UUID resourceId);

    boolean existsByOrganizationIdAndResourceIdAndSportIdAndActiveTrue(
            UUID organizationId,
            UUID resourceId,
            UUID sportId);
}
