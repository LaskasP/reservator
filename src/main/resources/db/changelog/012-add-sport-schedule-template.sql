--liquibase formatted sql

--changeset reservator:012-add-sport-schedule-template
ALTER TABLE resource_sport_configuration ADD COLUMN schedule_template_id UUID;
ALTER TABLE resource_sport_configuration
    ADD CONSTRAINT fk_resource_sport_configuration_template_organization
        FOREIGN KEY (schedule_template_id, organization_id)
        REFERENCES schedule_template (id, organization_id);
