package com.skouna.reservator.catalog.organization;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

interface OrganizationRepository extends JpaRepository<OrganizationEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT organization FROM OrganizationEntity organization WHERE organization.id = :organizationId")
    Optional<OrganizationEntity> findByIdForUpdate(
            @Param("organizationId") UUID organizationId);
}
