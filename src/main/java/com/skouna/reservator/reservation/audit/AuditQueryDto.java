package com.skouna.reservator.reservation.audit;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

final class AuditQueryDto {

    private AuditQueryDto() {
    }

    @Schema(name = "OrganizationAuditPage", description = "A page of organization audit entries visible to the caller.")
    record Response(
            @Schema(description = "Visible audit entries on this page.")
            List<Entry> items,
            @Schema(description = "Zero-based page index.", example = "0")
            int page,
            @Schema(description = "Maximum number of entries per page.", example = "20")
            int size,
            @Schema(description = "Total number of matching visible entries.", example = "25")
            long totalElements,
            @Schema(description = "Number of pages across all matching visible entries.", example = "2")
            int totalPages) {

        static Response from(AuditQueryService.AuditPage page) {
            return new Response(page.items().stream().map(Entry::from).toList(), page.page(),
                    page.size(), page.totalElements(), page.totalPages());
        }
    }

    @Schema(name = "OrganizationAuditEntry", description = "Immutable audit evidence for a privileged action.")
    record Entry(
            @Schema(description = "Audit entry identifier.", example = "123e4567-e89b-12d3-a456-426614174000")
            UUID id,
            @Schema(description = "Opaque internal actor identifier.", example = "123e4567-e89b-12d3-a456-426614174001")
            UUID actorId,
            @Schema(description = "Owning organization identifier.", example = "123e4567-e89b-12d3-a456-426614174002")
            UUID organizationId,
            @Schema(description = "Privileged action code.", example = "BOOKING_POLICY_CONFIGURED")
            String action,
            @Schema(description = "Type of object changed by the action.", example = "BOOKING_POLICY")
            String targetType,
            @Schema(description = "Identifier of the changed object.", example = "123e4567-e89b-12d3-a456-426614174002")
            UUID targetId,
            @Schema(description = "UTC instant when the change occurred.", example = "2026-07-15T12:00:00Z")
            Instant occurredAt,
            @Schema(description = "Correlation identifier for following the originating command.", example = "policy-change-20260715")
            String correlationId,
            @Schema(description = "Safe before and after evidence recorded with the change.",
                    example = "before={holdTtlMinutes=5};after={holdTtlMinutes=10}")
            String safeData) {

        static Entry from(AuditQueryService.AuditItem entry) {
            return new Entry(entry.id(), entry.actorId(), entry.organizationId(), entry.action(),
                    entry.targetType(), entry.targetId(), entry.occurredAt(), entry.correlationId(), entry.safeData());
        }
    }
}

