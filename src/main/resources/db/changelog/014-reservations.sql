--liquibase formatted sql

--changeset reservator:014-reservations
CREATE TABLE hold_guard (
    organization_id UUID NOT NULL REFERENCES reservator_organization(id),
    customer_id UUID NOT NULL REFERENCES user_account(id),
    PRIMARY KEY (organization_id, customer_id)
);

CREATE TABLE reservation (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL,
    venue_id UUID NOT NULL,
    resource_id UUID NOT NULL,
    sport_id UUID NOT NULL REFERENCES sport(id),
    reserved_for_type VARCHAR(10) NOT NULL,
    reserved_for_id VARCHAR(255) NOT NULL,
    created_by_user_id UUID NOT NULL REFERENCES user_account(id),
    starts_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ends_at TIMESTAMP WITH TIME ZONE NOT NULL,
    blocking_end TIMESTAMP WITH TIME ZONE NOT NULL,
    zone_id VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL,
    confirmation_mode VARCHAR(32) NOT NULL,
    hold_expires_at TIMESTAMP WITH TIME ZONE,
    cancellation_deadline TIMESTAMP WITH TIME ZONE NOT NULL,
    approval_timeout_minutes INTEGER NOT NULL,
    approval_deadline TIMESTAMP WITH TIME ZONE,
    attendance VARCHAR(16) NOT NULL DEFAULT 'UNRECORDED',
    UNIQUE (id, organization_id),
    FOREIGN KEY (resource_id, organization_id) REFERENCES bookable_resource(id, organization_id),
    FOREIGN KEY (venue_id, organization_id) REFERENCES venue(id, organization_id),
    CHECK (starts_at < ends_at AND ends_at <= blocking_end),
    CHECK (reserved_for_type IN ('USER','GUEST')),
    CHECK (status IN ('HELD','CONFIRMED','PENDING_APPROVAL','CANCELLED','EXPIRED','REJECTED')),
    CHECK (attendance IN ('UNRECORDED','ATTENDED','NO_SHOW'))
);

CREATE INDEX idx_reservation_resource ON reservation(organization_id, resource_id, starts_at);
CREATE INDEX idx_reservation_customer ON reservation(organization_id, reserved_for_id, status);

CREATE TABLE reservation_transition (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL,
    reservation_id UUID NOT NULL,
    from_status VARCHAR(32),
    to_status VARCHAR(32) NOT NULL,
    reason_code VARCHAR(64),
    note VARCHAR(1000),
    changed_by UUID REFERENCES user_account(id),
    changed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    correlation_id VARCHAR(128) NOT NULL,
    FOREIGN KEY (reservation_id, organization_id) REFERENCES reservation(id, organization_id)
);
