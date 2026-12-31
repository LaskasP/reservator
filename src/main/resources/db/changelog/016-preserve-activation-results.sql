--liquibase formatted sql

--changeset reservator:016-preserve-activation-results dbms:postgresql
-- Venue activity was immutable before this release. Capture it before allowing edits.
UPDATE idempotency_record i
SET result_payload = CAST(json_build_object(
        'resource', json_build_object('id', r.id, 'organizationId', r.organization_id,
            'venueId', r.venue_id, 'name', r.name, 'description', r.description, 'active', true),
        'eligibleForAvailability', v.active) AS TEXT),
    result_id = NULL
FROM bookable_resource r JOIN venue v ON v.id = r.venue_id AND v.organization_id = r.organization_id
WHERE i.organization_id = r.organization_id AND i.result_id = r.id
    AND i.operation = 'ACTIVATE_BOOKABLE_RESOURCE' AND i.result_payload IS NULL;
