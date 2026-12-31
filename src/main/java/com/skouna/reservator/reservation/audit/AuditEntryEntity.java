package com.skouna.reservator.reservation.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_entry")
class AuditEntryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "actor_user_id", nullable = false)
    private UUID actorUserId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(nullable = false, length = 64)
    private String action;

    @Column(name = "target_type", nullable = false, length = 64)
    private String targetType;

    @Column(name = "target_id", nullable = false)
    private UUID targetId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "correlation_id", nullable = false, length = 128)
    private String correlationId;

    @Column(name = "safe_data", nullable = false, columnDefinition = "TEXT")
    private String safeData;

    @Column(name = "privileged_note", length = 1000)
    private String privilegedNote;

    protected AuditEntryEntity() {
    }

    AuditEntryEntity(
            UUID actorUserId,
            UUID organizationId,
            String action,
            String targetType,
            UUID targetId,
            Instant occurredAt,
            String correlationId,
            String safeData,
            String privilegedNote) {
        this.actorUserId = actorUserId;
        this.organizationId = organizationId;
        this.action = action;
        this.targetType = targetType;
        this.targetId = targetId;
        this.occurredAt = occurredAt;
        this.correlationId = correlationId;
        this.safeData = safeData;
        this.privilegedNote = privilegedNote;
    }

    UUID getId() {
        return id;
    }

    UUID getActorUserId() {
        return actorUserId;
    }

    UUID getOrganizationId() {
        return organizationId;
    }

    String getAction() {
        return action;
    }

    String getTargetType() {
        return targetType;
    }

    UUID getTargetId() {
        return targetId;
    }

    Instant getOccurredAt() {
        return occurredAt;
    }

    String getCorrelationId() {
        return correlationId;
    }

    String getSafeData() {
        return safeData;
    }
}
