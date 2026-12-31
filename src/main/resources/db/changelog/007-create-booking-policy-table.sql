--liquibase formatted sql

--changeset reservator:007-create-booking-policy-table
CREATE TABLE organization_booking_policy (
    organization_id             UUID        PRIMARY KEY
        REFERENCES reservator_organization (id),
    hold_ttl_minutes            INTEGER     NOT NULL,
    minimum_notice_minutes      INTEGER     NOT NULL,
    maximum_advance_days        INTEGER     NOT NULL,
    confirmation_mode           VARCHAR(32) NOT NULL,
    cancellation_cutoff_minutes INTEGER     NOT NULL,
    approval_timeout_minutes    INTEGER     NOT NULL,
    CONSTRAINT ck_booking_policy_hold_ttl
        CHECK (hold_ttl_minutes > 0),
    CONSTRAINT ck_booking_policy_minimum_notice
        CHECK (minimum_notice_minutes >= 0),
    CONSTRAINT ck_booking_policy_maximum_advance
        CHECK (maximum_advance_days > 0),
    CONSTRAINT ck_booking_policy_confirmation_mode
        CHECK (confirmation_mode IN ('AUTO_CONFIRM', 'MANUAL_APPROVAL')),
    CONSTRAINT ck_booking_policy_cancellation_cutoff
        CHECK (cancellation_cutoff_minutes >= 0),
    CONSTRAINT ck_booking_policy_approval_timeout
        CHECK (approval_timeout_minutes > 0)
);
