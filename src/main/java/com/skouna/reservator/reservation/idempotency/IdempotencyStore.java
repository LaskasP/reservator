package com.skouna.reservator.reservation.idempotency;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

@Component
class IdempotencyStore {

    private static final String CLAIM = """
            INSERT INTO idempotency_record
                (id, actor_user_id, organization_id, operation, idempotency_key, request_fingerprint, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;

    private final JdbcTemplate template;
    private final JdbcClient jdbc;
    private final IdempotencyRecordRepository records;

    IdempotencyStore(JdbcTemplate template, JdbcClient jdbc, IdempotencyRecordRepository records) {
        this.template = template;
        this.jdbc = jdbc;
        this.records = records;
    }

    boolean claim(UUID id, IdempotencyService.CommandIdentity identity, String fingerprint, Instant now) {
        var postgres = template.execute((ConnectionCallback<Boolean>) connection ->
                "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName()));
        if (Boolean.TRUE.equals(postgres)) {
            // A retry waits for the competing claim without aborting its own transaction on a unique violation.
            return insert(CLAIM + "ON CONFLICT ON CONSTRAINT uk_idempotency_record_scope DO NOTHING",
                    id, identity, fingerprint, now);
        }
        try {
            return insert(CLAIM, id, identity, fingerprint, now);
        } catch (DuplicateKeyException ignored) {
            // H2 rolls back the duplicate statement and keeps the transaction usable.
            return false;
        }
    }

    private boolean insert(
            String sql, UUID id, IdempotencyService.CommandIdentity identity, String fingerprint, Instant now) {
        return jdbc.sql(sql)
                .params(id, identity.actorUserId(), identity.organizationId(),
                        identity.operation(), identity.idempotencyKey(), fingerprint, now.atOffset(ZoneOffset.UTC))
                .update() == 1;
    }

    void expire(IdempotencyService.CommandIdentity identity, Instant cutoff) {
        // A setup command may have queued a JPA insert in the same transaction.
        records.flush();
        jdbc.sql("""
                DELETE FROM idempotency_record WHERE actor_user_id = ? AND organization_id = ?
                AND operation = ? AND idempotency_key = ? AND created_at <= ?
                """).params(identity.actorUserId(), identity.organizationId(), identity.operation(),
                        identity.idempotencyKey(), cutoff.atOffset(ZoneOffset.UTC)).update();
    }

    void complete(UUID id, UUID organizationId, String payload) {
        jdbc.sql("UPDATE idempotency_record SET result_payload = ? WHERE id = ? AND organization_id = ?")
                .params(payload, id, organizationId)
                .update();
    }

    Optional<StoredResult> find(IdempotencyService.CommandIdentity identity) {
        // The scalar projection reads current column values after JDBC expiry and completion.
        return records.findByActorUserIdAndOrganizationIdAndOperationAndIdempotencyKey(
                identity.actorUserId(), identity.organizationId(), identity.operation(), identity.idempotencyKey());
    }

    void recordResult(IdempotencyService.CommandIdentity identity, String fingerprint, UUID resultId, Instant now) {
        records.save(new IdempotencyRecordEntity(
                identity.actorUserId(), identity.organizationId(), identity.operation(),
                identity.idempotencyKey(), fingerprint, resultId, now));
    }

    void cleanup(Instant cutoff) {
        records.deleteExpired(cutoff);
    }

    record StoredResult(String requestFingerprint, UUID resultId, String resultPayload) {
    }
}

