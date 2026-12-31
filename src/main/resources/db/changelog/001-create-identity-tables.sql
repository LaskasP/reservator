--liquibase formatted sql

--changeset reservator:001-create-identity-tables
CREATE TABLE user_account (
    id UUID PRIMARY KEY
);

CREATE TABLE oidc_identity (
    id              UUID         PRIMARY KEY,
    issuer          VARCHAR(512) NOT NULL,
    subject         VARCHAR(255) NOT NULL,
    user_account_id UUID         NOT NULL REFERENCES user_account(id),
    CONSTRAINT uk_oidc_identity_issuer_subject UNIQUE (issuer, subject)
);
