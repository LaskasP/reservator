--liquibase formatted sql

--changeset reservator:017-schedule-overrides
CREATE TABLE schedule_override (
    id              UUID PRIMARY KEY,
    organization_id UUID NOT NULL,
    resource_id     UUID NOT NULL,
    sport_id        UUID,
    local_date      DATE NOT NULL,
    CONSTRAINT uk_schedule_override_id_organization UNIQUE (id, organization_id),
    CONSTRAINT uk_schedule_override_scope_date
        UNIQUE NULLS NOT DISTINCT (organization_id, resource_id, sport_id, local_date),
    CONSTRAINT fk_schedule_override_resource_organization
        FOREIGN KEY (resource_id, organization_id)
        REFERENCES bookable_resource (id, organization_id),
    CONSTRAINT fk_schedule_override_resource_sport
        FOREIGN KEY (organization_id, resource_id, sport_id)
        REFERENCES resource_sport_configuration (organization_id, resource_id, sport_id)
);

CREATE TABLE schedule_override_window (
    schedule_override_id UUID NOT NULL,
    organization_id      UUID NOT NULL,
    start_time           TIME NOT NULL,
    end_time             TIME NOT NULL,
    end_day_offset       INTEGER NOT NULL,
    CONSTRAINT pk_schedule_override_window PRIMARY KEY (schedule_override_id, start_time),
    CONSTRAINT fk_schedule_override_window_organization
        FOREIGN KEY (schedule_override_id, organization_id) REFERENCES schedule_override (id, organization_id),
    CONSTRAINT ck_schedule_override_window_end_day_offset CHECK (end_day_offset IN (0, 1)),
    CONSTRAINT ck_schedule_override_window_same_day_order CHECK (end_day_offset = 1 OR start_time < end_time)
);
