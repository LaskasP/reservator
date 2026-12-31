--liquibase formatted sql

--changeset reservator:005-create-audit-table
CREATE TABLE audit_entry (
    id              UUID          PRIMARY KEY,
    actor_user_id   UUID          NOT NULL REFERENCES user_account(id),
    organization_id UUID          NOT NULL REFERENCES reservator_organization(id),
    action          VARCHAR(64)   NOT NULL,
    target_type     VARCHAR(64)   NOT NULL,
    target_id       UUID          NOT NULL,
    occurred_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    correlation_id  VARCHAR(128)  NOT NULL,
    safe_data       VARCHAR(4000) NOT NULL
);

CREATE INDEX idx_audit_entry_organization_target
    ON audit_entry (organization_id, target_type, target_id, occurred_at);
