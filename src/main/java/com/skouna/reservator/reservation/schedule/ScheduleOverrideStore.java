package com.skouna.reservator.reservation.schedule;

import com.skouna.reservator.reservation.schedule.ScheduleOverrideService.Window;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
class ScheduleOverrideStore {

    private final ScheduleOverrideRepository overrides;
    private final EntityManager entityManager;

    ScheduleOverrideStore(ScheduleOverrideRepository overrides, EntityManager entityManager) {
        this.overrides = overrides;
        this.entityManager = entityManager;
    }

    UUID replace(UUID organizationId, UUID resourceId, UUID sportId, LocalDate date, List<Window> windows) {
        var override = find(organizationId, resourceId, sportId, date)
                .orElseGet(() -> new ScheduleOverrideEntity(organizationId, resourceId, sportId, date));
        override.replaceWindows(windows);
        // Preview can roll back without a follow-up read. Flush to enforce constraints before reporting impact.
        var saved = overrides.saveAndFlush(override);
        // Compare and calculate from the stored times when the database rounds fractional seconds.
        entityManager.refresh(saved);
        return saved.id();
    }

    Optional<UUID> findId(UUID organizationId, UUID resourceId, UUID sportId, LocalDate date) {
        return find(organizationId, resourceId, sportId, date).map(ScheduleOverrideEntity::id);
    }

    List<Window> findWindows(UUID organizationId, UUID resourceId, UUID sportId, LocalDate date) {
        return find(organizationId, resourceId, sportId, date).map(ScheduleOverrideEntity::windows).orElseGet(List::of);
    }

    List<DatedOverride> findRange(UUID organizationId, UUID resourceId, UUID sportId, LocalDate from, LocalDate to) {
        return overrides.findRange(organizationId, resourceId, sportId, from, to).stream()
                .map(override -> new DatedOverride(override.sportId(), override.localDate(), override.windows()))
                .toList();
    }

    private Optional<ScheduleOverrideEntity> find(UUID organizationId, UUID resourceId, UUID sportId, LocalDate date) {
        return overrides.findByOrganizationIdAndResourceIdAndSportIdAndLocalDate(organizationId, resourceId, sportId, date);
    }

    record DatedOverride(UUID sportId, LocalDate date, List<Window> windows) {
    }
}
