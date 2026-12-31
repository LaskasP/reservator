--liquibase formatted sql

--changeset reservator:018-attendance-note
ALTER TABLE audit_entry ADD COLUMN privileged_note VARCHAR(1000);

