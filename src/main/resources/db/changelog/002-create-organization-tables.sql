--liquibase formatted sql

--changeset reservator:002-create-organization-tables
CREATE TABLE reservator_organization (
    id   UUID         PRIMARY KEY,
    name VARCHAR(255) NOT NULL
);

CREATE TABLE organization_membership (
    id              UUID        PRIMARY KEY,
    organization_id UUID        NOT NULL REFERENCES reservator_organization(id),
    user_id         UUID        NOT NULL REFERENCES user_account(id),
    role            VARCHAR(16) NOT NULL,
    CONSTRAINT uk_organization_membership_organization_user UNIQUE (organization_id, user_id),
    CONSTRAINT uk_organization_membership_user UNIQUE (user_id),
    CONSTRAINT ck_organization_membership_role CHECK (role IN ('STAFF', 'ADMIN'))
);
