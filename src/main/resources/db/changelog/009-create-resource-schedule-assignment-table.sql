--liquibase formatted sql

--changeset reservator:009-create-resource-schedule-assignment-table
CREATE TABLE resource_schedule_assignment (
    resource_id          UUID PRIMARY KEY,
    organization_id      UUID NOT NULL,
    schedule_template_id UUID NOT NULL,
    CONSTRAINT uk_resource_schedule_assignment_resource_organization
        UNIQUE (resource_id, organization_id),
    CONSTRAINT fk_resource_schedule_assignment_resource_organization
        FOREIGN KEY (resource_id, organization_id)
        REFERENCES bookable_resource (id, organization_id),
    CONSTRAINT fk_resource_schedule_assignment_template_organization
        FOREIGN KEY (schedule_template_id, organization_id)
        REFERENCES schedule_template (id, organization_id)
);
