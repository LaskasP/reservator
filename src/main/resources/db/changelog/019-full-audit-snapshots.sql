--liquibase formatted sql

--changeset reservator:019-full-audit-snapshots
ALTER TABLE audit_entry ALTER COLUMN safe_data SET DATA TYPE TEXT;
