package com.skouna.reservator.catalog.resource;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

interface BookableResourceRepository
        extends JpaRepository<BookableResourceEntity, UUID> {

    Optional<BookableResourceEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    Optional<BookableResourceEntity> findByIdAndOrganizationIdAndVenueId(
            UUID id,
            UUID organizationId,
            UUID venueId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<BookableResourceEntity> findForUpdateByIdAndOrganizationIdAndVenueId(
            UUID id, UUID organizationId, UUID venueId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<BookableResourceEntity> findByOrganizationIdAndVenueIdOrderById(UUID organizationId, UUID venueId);

    List<BookableResourceEntity> findByOrganizationIdAndVenueIdAndActiveTrue(
            UUID organizationId, UUID venueId);

    @Query("""
            select r.organizationId as organizationId, r.venueId as venueId
            from BookableResourceEntity r where r.id = :resourceId
            """)
    Optional<ScopeProjection> findScopeById(@Param("resourceId") UUID resourceId);

    interface ScopeProjection {

        UUID getOrganizationId();

        UUID getVenueId();
    }
}
