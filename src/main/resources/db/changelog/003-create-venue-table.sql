--liquibase formatted sql

--changeset reservator:003-create-venue-table
CREATE TABLE venue (
    id              UUID          PRIMARY KEY,
    organization_id UUID          NOT NULL REFERENCES reservator_organization(id),
    name            VARCHAR(255)  NOT NULL,
    address_line_1  VARCHAR(255)  NOT NULL,
    address_line_2  VARCHAR(255),
    city            VARCHAR(255)  NOT NULL,
    region          VARCHAR(255),
    postal_code     VARCHAR(32)   NOT NULL,
    country_code    VARCHAR(2)    NOT NULL,
    latitude        DECIMAL(9, 6) NOT NULL,
    longitude       DECIMAL(9, 6) NOT NULL,
    time_zone       VARCHAR(64)   NOT NULL,
    active          BOOLEAN       NOT NULL,
    CONSTRAINT uk_venue_id_organization UNIQUE (id, organization_id),
    CONSTRAINT ck_venue_latitude CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT ck_venue_longitude CHECK (longitude BETWEEN -180 AND 180),
    CONSTRAINT ck_venue_country_code CHECK (LENGTH(country_code) = 2)
);
