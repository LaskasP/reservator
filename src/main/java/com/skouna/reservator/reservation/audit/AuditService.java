package com.skouna.reservator.reservation.audit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuditService {

    private final AuditEntryRepository repository;

    private final Clock clock;

    AuditService(AuditEntryRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    public void record(RecordAuditCommand command) {
        repository.save(new AuditEntryEntity(
                command.actorUserId(),
                command.organizationId(),
                command.action(),
                command.targetType(),
                command.targetId(),
                clock.instant(),
                command.correlationId(),
                command.safeData(),
                command.privilegedNote()));
    }

    @Transactional(readOnly = true)
    public Optional<AuditEntryResult> findLatest(
            UUID organizationId,
            String targetType,
            UUID targetId) {
        return repository
                .findFirstByOrganizationIdAndTargetTypeAndTargetIdOrderByOccurredAtDesc(
                        organizationId,
                        targetType,
                        targetId)
                .map(this::toResult);
    }

    private AuditEntryResult toResult(AuditEntryEntity entry) {
        return new AuditEntryResult(
                entry.getActorUserId(),
                entry.getOrganizationId(),
                entry.getAction(),
                entry.getTargetType(),
                entry.getTargetId(),
                entry.getOccurredAt(),
                entry.getCorrelationId(),
                entry.getSafeData());
    }

    public record RecordAuditCommand(
            UUID actorUserId,
            UUID organizationId,
            String action,
            String targetType,
            UUID targetId,
            String correlationId,
            String safeData,
            String privilegedNote) {
        public RecordAuditCommand(
                UUID actorUserId, UUID organizationId, String action, String targetType, UUID targetId,
                String correlationId, String safeData) {
            this(actorUserId, organizationId, action, targetType, targetId, correlationId, safeData, null);
        }

        public RecordAuditCommand {
            if (correlationId == null || correlationId.isBlank()) {
                correlationId = UUID.randomUUID().toString();
            }
        }
    }

    public record AuditEntryResult(
            UUID actorUserId,
            UUID organizationId,
            String action,
            String targetType,
            UUID targetId,
            Instant occurredAt,
            String correlationId,
            String safeData) {
    }
}
