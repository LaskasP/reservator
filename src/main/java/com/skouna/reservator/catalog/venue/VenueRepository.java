package com.skouna.reservator.catalog.venue;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

interface VenueRepository extends JpaRepository<VenueEntity, UUID> {

    Optional<VenueEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<VenueEntity> findForUpdateByIdAndOrganizationId(UUID id, UUID organizationId);

    @Query("""
            select v from VenueEntity v
            where v.id = :venueId and v.active = true
                and exists (select 1 from OrganizationEntity o where o.id = v.organizationId and o.active = true)
            """)
    Optional<VenueEntity> findActiveVenue(@Param("venueId") UUID venueId);
}
