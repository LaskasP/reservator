--liquibase formatted sql

--changeset reservator:013-booking-idempotency
ALTER TABLE idempotency_record ALTER COLUMN result_id DROP NOT NULL;
ALTER TABLE idempotency_record ADD COLUMN result_payload TEXT;
CREATE INDEX ix_idempotency_record_created_at ON idempotency_record (created_at);

