--liquibase formatted sql

--changeset reservator:015-physical-blocks
CREATE TABLE booking_block (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL,
    venue_id UUID NOT NULL,
    resource_id UUID,
    starts_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ends_at TIMESTAMP WITH TIME ZONE NOT NULL,
    reason VARCHAR(255) NOT NULL,
    CHECK (starts_at < ends_at),
    FOREIGN KEY (venue_id, organization_id) REFERENCES venue(id, organization_id),
    FOREIGN KEY (resource_id, organization_id) REFERENCES bookable_resource(id, organization_id)
);

CREATE INDEX idx_block_venue ON booking_block(organization_id, venue_id, starts_at);
