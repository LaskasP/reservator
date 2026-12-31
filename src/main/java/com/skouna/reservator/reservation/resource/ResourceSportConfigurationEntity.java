package com.skouna.reservator.reservation.resource;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "resource_sport_configuration")
class ResourceSportConfigurationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "resource_id", nullable = false)
    private UUID resourceId;

    @Column(name = "sport_id", nullable = false)
    private UUID sportId;

    @Column(name = "schedule_template_id")
    private UUID scheduleTemplateId;

    @Column(name = "start_interval_minutes", nullable = false)
    private int startIntervalMinutes;

    @Column(name = "post_booking_buffer_minutes", nullable = false)
    private int postBookingBufferMinutes;

    @Column(nullable = false)
    private boolean active;

    protected ResourceSportConfigurationEntity() {
    }

    ResourceSportConfigurationEntity(
            UUID organizationId,
            UUID resourceId,
            UUID sportId) {
        this.organizationId = organizationId;
        this.resourceId = resourceId;
        this.sportId = sportId;
    }

    void configure(int startIntervalMinutes, int postBookingBufferMinutes, UUID scheduleTemplateId) {
        this.scheduleTemplateId = scheduleTemplateId;
        this.startIntervalMinutes = startIntervalMinutes;
        this.postBookingBufferMinutes = postBookingBufferMinutes;
        active = true;
    }

    UUID getId() {
        return id;
    }

    UUID getOrganizationId() {
        return organizationId;
    }

    UUID getResourceId() {
        return resourceId;
    }

    UUID getSportId() {
        return sportId;
    }

    UUID getScheduleTemplateId() {
        return scheduleTemplateId;
    }

    int getStartIntervalMinutes() {
        return startIntervalMinutes;
    }

    int getPostBookingBufferMinutes() {
        return postBookingBufferMinutes;
    }

    boolean isActive() {
        return active;
    }
}
