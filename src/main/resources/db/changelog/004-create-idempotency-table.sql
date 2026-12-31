--liquibase formatted sql

--changeset reservator:004-create-idempotency-table
CREATE TABLE idempotency_record (
    id                  UUID         PRIMARY KEY,
    actor_user_id       UUID         NOT NULL REFERENCES user_account(id),
    organization_id     UUID         NOT NULL REFERENCES reservator_organization(id),
    operation           VARCHAR(64)  NOT NULL,
    idempotency_key     UUID         NOT NULL,
    request_fingerprint VARCHAR(64)  NOT NULL,
    result_id           UUID         NOT NULL,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_idempotency_record_scope UNIQUE (
        actor_user_id,
        organization_id,
        operation,
        idempotency_key
    )
);
