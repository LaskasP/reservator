package com.skouna.reservator.catalog.organization;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

interface OrganizationMembershipRepository extends JpaRepository<OrganizationMembershipEntity, UUID> {

    Optional<OrganizationMembershipEntity> findByOrganizationIdAndUserId(UUID organizationId, UUID userId);

    Optional<OrganizationMembershipEntity> findByUserId(UUID userId);

    boolean existsByOrganizationIdAndUserIdAndRole(
            UUID organizationId,
            UUID userId,
            OrganizationRole role);
}
