--liquibase formatted sql

--changeset reservator:008-create-schedule-template-tables
CREATE TABLE schedule_template (
    id              UUID         PRIMARY KEY,
    organization_id UUID         NOT NULL REFERENCES reservator_organization (id),
    name            VARCHAR(255) NOT NULL,
    CONSTRAINT uk_schedule_template_id_organization
        UNIQUE (id, organization_id),
    CONSTRAINT uk_schedule_template_organization_name
        UNIQUE (organization_id, name)
);

CREATE TABLE schedule_window (
    id                   UUID        PRIMARY KEY,
    organization_id      UUID        NOT NULL,
    schedule_template_id UUID        NOT NULL,
    day_of_week          VARCHAR(16) NOT NULL,
    start_time           TIME        NOT NULL,
    end_time             TIME        NOT NULL,
    end_day_offset       INTEGER     NOT NULL,
    CONSTRAINT fk_schedule_window_template_organization
        FOREIGN KEY (schedule_template_id, organization_id)
        REFERENCES schedule_template (id, organization_id),
    CONSTRAINT ck_schedule_window_day_of_week
        CHECK (day_of_week IN (
            'MONDAY',
            'TUESDAY',
            'WEDNESDAY',
            'THURSDAY',
            'FRIDAY',
            'SATURDAY',
            'SUNDAY'
        )),
    CONSTRAINT ck_schedule_window_end_day_offset
        CHECK (end_day_offset IN (0, 1)),
    CONSTRAINT ck_schedule_window_same_day_order
        CHECK (end_day_offset = 1 OR start_time < end_time)
);
