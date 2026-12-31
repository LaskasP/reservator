--liquibase formatted sql

--changeset reservator:010-create-sport-and-resource-sport-tables
CREATE TABLE sport (
    id           UUID         PRIMARY KEY,
    code         VARCHAR(64)  NOT NULL,
    display_name VARCHAR(255) NOT NULL,
    active       BOOLEAN      NOT NULL,
    CONSTRAINT uk_sport_code UNIQUE (code)
);

INSERT INTO sport (id, code, display_name, active)
VALUES ('00000000-0000-0000-0000-000000000001', 'padel', 'Padel', TRUE);

CREATE TABLE resource_sport_configuration (
    id                          UUID    PRIMARY KEY,
    organization_id             UUID    NOT NULL,
    resource_id                 UUID    NOT NULL,
    sport_id                    UUID    NOT NULL REFERENCES sport (id),
    start_interval_minutes      INTEGER NOT NULL,
    post_booking_buffer_minutes INTEGER NOT NULL,
    active                      BOOLEAN NOT NULL,
    CONSTRAINT uk_resource_sport_configuration_id_organization
        UNIQUE (id, organization_id),
    CONSTRAINT uk_resource_sport_configuration_scope
        UNIQUE (organization_id, resource_id, sport_id),
    CONSTRAINT fk_resource_sport_configuration_resource_organization
        FOREIGN KEY (resource_id, organization_id)
        REFERENCES bookable_resource (id, organization_id),
    CONSTRAINT ck_resource_sport_start_interval
        CHECK (start_interval_minutes > 0),
    CONSTRAINT ck_resource_sport_post_booking_buffer
        CHECK (post_booking_buffer_minutes >= 0)
);

CREATE TABLE resource_sport_duration (
    id               UUID    PRIMARY KEY,
    organization_id  UUID    NOT NULL,
    configuration_id UUID    NOT NULL,
    duration_minutes INTEGER NOT NULL,
    CONSTRAINT uk_resource_sport_duration
        UNIQUE (configuration_id, duration_minutes),
    CONSTRAINT fk_resource_sport_duration_configuration_organization
        FOREIGN KEY (configuration_id, organization_id)
        REFERENCES resource_sport_configuration (id, organization_id),
    CONSTRAINT ck_resource_sport_duration_positive
        CHECK (duration_minutes > 0)
);
