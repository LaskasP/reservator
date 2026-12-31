package com.skouna.reservator.reservation.schedule;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface ScheduleOverrideRepository extends JpaRepository<ScheduleOverrideEntity, UUID> {

    Optional<ScheduleOverrideEntity> findByOrganizationIdAndResourceIdAndSportIdAndLocalDate(
            UUID organizationId, UUID resourceId, UUID sportId, LocalDate localDate);

    @Query("""
            SELECT o FROM ScheduleOverrideEntity o
            LEFT JOIN FETCH o.windows
            WHERE o.organizationId = :organizationId AND o.resourceId = :resourceId
              AND (o.sportId IS NULL OR o.sportId = :sportId)
              AND o.localDate BETWEEN :from AND :to
            """)
    List<ScheduleOverrideEntity> findRange(UUID organizationId, UUID resourceId, UUID sportId, LocalDate from, LocalDate to);
}
