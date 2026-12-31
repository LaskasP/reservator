package com.skouna.reservator.catalog.organization;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

interface OrganizationMembershipRepository extends JpaRepository<OrganizationMembershipEntity, UUID> {

    boolean existsByOrganizationIdAndUserIdAndRole(
            UUID organizationId,
            UUID userId,
            OrganizationRole role);
}
