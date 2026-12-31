--liquibase formatted sql

--changeset reservator:011-add-organization-activity
ALTER TABLE reservator_organization ADD COLUMN active BOOLEAN DEFAULT TRUE NOT NULL;
