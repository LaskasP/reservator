--liquibase formatted sql

--changeset reservator:006-create-bookable-resource-table
CREATE TABLE bookable_resource (
    id              UUID          PRIMARY KEY,
    organization_id UUID          NOT NULL,
    venue_id        UUID          NOT NULL,
    name            VARCHAR(255)  NOT NULL,
    description     VARCHAR(1000),
    active          BOOLEAN       NOT NULL,
    CONSTRAINT uk_bookable_resource_id_organization
        UNIQUE (id, organization_id),
    CONSTRAINT fk_bookable_resource_venue_organization
        FOREIGN KEY (venue_id, organization_id)
        REFERENCES venue (id, organization_id)
);
