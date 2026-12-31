package com.skouna.reservator.reservation.idempotency;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "idempotency_record",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_idempotency_record_scope",
                columnNames = {
                        "actor_user_id",
                        "organization_id",
                        "operation",
                        "idempotency_key"
                }))
class IdempotencyRecordEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "actor_user_id", nullable = false)
    private UUID actorUserId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(nullable = false, length = 64)
    private String operation;

    @Column(name = "idempotency_key", nullable = false)
    private UUID idempotencyKey;

    @Column(name = "request_fingerprint", nullable = false, length = 64)
    private String requestFingerprint;

    @Column(name = "result_id")
    private UUID resultId;

    @Column(name = "result_payload")
    private String resultPayload;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected IdempotencyRecordEntity() {
    }

    IdempotencyRecordEntity(
            UUID actorUserId,
            UUID organizationId,
            String operation,
            UUID idempotencyKey,
            String requestFingerprint,
            UUID resultId,
            Instant createdAt) {
        this.actorUserId = actorUserId;
        this.organizationId = organizationId;
        this.operation = operation;
        this.idempotencyKey = idempotencyKey;
        this.requestFingerprint = requestFingerprint;
        this.resultId = resultId;
        this.createdAt = createdAt;
    }

    String getRequestFingerprint() {
        return requestFingerprint;
    }

    String getResultPayload() {
        return resultPayload;
    }

    UUID getResultId() {
        return resultId;
    }
}
