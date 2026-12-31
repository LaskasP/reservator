package com.skouna.reservator.reservation.schedule;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "resource_schedule_assignment")
class ResourceScheduleAssignmentEntity {

    @Id
    @Column(name = "resource_id", nullable = false)
    private UUID resourceId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "schedule_template_id", nullable = false)
    private UUID scheduleTemplateId;

    protected ResourceScheduleAssignmentEntity() {
    }

    ResourceScheduleAssignmentEntity(UUID resourceId, UUID organizationId) {
        this.resourceId = resourceId;
        this.organizationId = organizationId;
    }

    void assign(UUID scheduleTemplateId) {
        this.scheduleTemplateId = scheduleTemplateId;
    }

    UUID getResourceId() {
        return resourceId;
    }

    UUID getOrganizationId() {
        return organizationId;
    }

    UUID getScheduleTemplateId() {
        return scheduleTemplateId;
    }
}
