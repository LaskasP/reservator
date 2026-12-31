package com.skouna.reservator.reservation.audit;

import com.skouna.reservator.catalog.organization.OrganizationRole;
import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.ResourceNotFoundException;
import com.skouna.reservator.exception.UnprocessableEntityException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class AuditQueryService {

    private final OrganizationService organizations;
    private final AuditEntryRepository repository;

    AuditQueryService(OrganizationService organizations, AuditEntryRepository repository) {
        this.organizations = organizations;
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public AuditPage list(AuditQuery command) {
        var role = organizations.requireStaff(command.organizationId(), command.callerId());
        var direction = validate(command);
        var visible = visibleTo(command.organizationId(), role);
        var actor = equalTo("actorUserId", command.actorId());
        var target = equalTo("targetId", command.targetId()).and(equalTo("targetType", command.targetType()));
        if (command.actorId() != null && !repository.exists(visible.and(actor))) {
            throw new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "Audit actor not found.");
        }
        if (command.targetId() != null && !repository.exists(visible.and(target))) {
            throw new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "Audit target not found.");
        }

        var filters = visible.and(actor).and(target)
                .and(equalTo("action", command.action()))
                .and(inTimeRange(command.from(), command.to()));
        var sort = Sort.by(direction, "occurredAt").and(Sort.by("id"));
        var pageable = PageRequest.of(command.page(), command.size(), sort);
        var page = repository.findAll(filters, pageable);
        return new AuditPage(page.stream().map(this::toItem).toList(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }

    private Specification<AuditEntryEntity> visibleTo(UUID organizationId, OrganizationRole role) {
        Specification<AuditEntryEntity> inOrganization = (entry, query, criteria) ->
                criteria.equal(entry.get("organizationId"), organizationId);
        if (role == OrganizationRole.ADMIN) {
            return inOrganization;
        }
        return inOrganization.and((entry, query, criteria) ->
                entry.get("targetType").in("RESERVATION", "RESOURCE_BLOCK"));
    }

    private Specification<AuditEntryEntity> equalTo(String field, Object value) {
        if (value == null) {
            return Specification.unrestricted();
        }
        return (entry, query, criteria) -> criteria.equal(entry.get(field), value);
    }

    private Specification<AuditEntryEntity> inTimeRange(Instant from, Instant to) {
        Specification<AuditEntryEntity> range = Specification.unrestricted();
        if (from != null) {
            range = range.and((entry, query, criteria) ->
                    criteria.greaterThanOrEqualTo(entry.<Instant>get("occurredAt"), from));
        }
        if (to != null) {
            range = range.and((entry, query, criteria) ->
                    criteria.lessThan(entry.<Instant>get("occurredAt"), to));
        }
        return range;
    }

    private Sort.Direction validate(AuditQuery query) {
        var errors = new ArrayList<UnprocessableEntityException.FieldProblem>();
        if (query.page() < 0 || (long) query.page() * query.size() > Integer.MAX_VALUE) {
            errors.add(problem("/page", "Page index is outside the supported range."));
        }
        if (query.size() < 1 || query.size() > 100) {
            errors.add(problem("/size", "Page size must be between 1 and 100."));
        }
        if (query.from() != null && query.to() != null && !query.from().isBefore(query.to())) {
            errors.add(problem("/to", "Range end must be after its start."));
        }
        var ascending = "occurredAt,asc".equals(query.sort());
        if (!ascending && !"occurredAt,desc".equals(query.sort())) {
            errors.add(problem("/sort", "Sort must be occurredAt,asc or occurredAt,desc."));
        }
        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException(ErrorCode.VALIDATION_FAILED,
                    "One or more query parameters are invalid.", errors);
        }
        return ascending ? Sort.Direction.ASC : Sort.Direction.DESC;
    }

    private UnprocessableEntityException.FieldProblem problem(String pointer, String detail) {
        return new UnprocessableEntityException.FieldProblem(pointer, "INVALID_VALUE", detail);
    }

    private AuditItem toItem(AuditEntryEntity entry) {
        return new AuditItem(entry.getId(), entry.getActorUserId(), entry.getOrganizationId(), entry.getAction(),
                entry.getTargetType(), entry.getTargetId(), entry.getOccurredAt(), entry.getCorrelationId(),
                entry.getSafeData());
    }

    public record AuditQuery(
            UUID organizationId, UUID callerId, Instant from, Instant to, UUID actorId, String action,
            String targetType, UUID targetId, int page, int size, String sort) {
    }

    public record AuditPage(List<AuditItem> items, int page, int size, long totalElements, int totalPages) {
        public AuditPage {
            items = List.copyOf(items);
        }
    }

    public record AuditItem(
            UUID id, UUID actorId, UUID organizationId, String action, String targetType, UUID targetId,
            Instant occurredAt, String correlationId, String safeData) {
    }
}

