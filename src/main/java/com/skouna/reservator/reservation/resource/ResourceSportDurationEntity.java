package com.skouna.reservator.reservation.resource;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "resource_sport_duration")
class ResourceSportDurationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "configuration_id", nullable = false)
    private UUID configurationId;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    protected ResourceSportDurationEntity() {
    }

    ResourceSportDurationEntity(
            UUID organizationId,
            UUID configurationId,
            int durationMinutes) {
        this.organizationId = organizationId;
        this.configurationId = configurationId;
        this.durationMinutes = durationMinutes;
    }

    int getDurationMinutes() {
        return durationMinutes;
    }
}
