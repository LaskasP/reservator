package com.skouna.reservator.reservation.schedule;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.reservation.audit.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class ResourceScheduleService {

    private final OrganizationService organizationService;
    private final VenueService venueService;
    private final BookableResourceService resourceService;
    private final ScheduleTemplateService templateService;
    private final ResourceScheduleAssignmentRepository repository;
    private final AuditService auditService;

    ResourceScheduleService(
            OrganizationService organizationService,
            VenueService venueService,
            BookableResourceService resourceService,
            ScheduleTemplateService templateService,
            ResourceScheduleAssignmentRepository repository,
            AuditService auditService) {
        this.organizationService = organizationService;
        this.venueService = venueService;
        this.resourceService = resourceService;
        this.templateService = templateService;
        this.repository = repository;
        this.auditService = auditService;
    }

    @Transactional
    public ResourceScheduleResult assign(AssignResourceScheduleCommand command) {
        organizationService.lockForAdminOperation(
                new OrganizationService.AdminOperationCommand(
                        command.organizationId(),
                        command.actorUserId()));
        venueService.get(command.organizationId(), command.venueId());
        resourceService.lock(
                command.organizationId(),
                command.venueId(),
                command.resourceId());
        templateService.get(
                command.organizationId(),
                command.scheduleTemplateId());

        var existing = repository.findByResourceIdAndOrganizationId(
                command.resourceId(), command.organizationId());
        var previousTemplateId = existing.map(ResourceScheduleAssignmentEntity::getScheduleTemplateId).orElse(null);
        var assignment = existing.orElseGet(() -> new ResourceScheduleAssignmentEntity(
                command.resourceId(),
                command.organizationId()));
        assignment.assign(command.scheduleTemplateId());
        var saved = repository.save(assignment);
        auditService.record(new AuditService.RecordAuditCommand(
                command.actorUserId(),
                command.organizationId(),
                "RESOURCE_SCHEDULE_ASSIGNED",
                "BOOKABLE_RESOURCE",
                command.resourceId(),
                command.correlationId(),
                "before=" + auditSnapshot(previousTemplateId) + ";after=" + auditSnapshot(saved.getScheduleTemplateId())));
        return toResult(saved);
    }

    private String auditSnapshot(UUID templateId) {
        return templateId == null ? "null" : "{scheduleTemplateId=" + templateId + "}";
    }

    @Transactional(readOnly = true)
    public boolean hasAssignment(UUID organizationId, UUID resourceId) {
        return repository
                .findByResourceIdAndOrganizationId(resourceId, organizationId)
                .isPresent();
    }

    @Transactional(readOnly = true)
    public List<ScheduleTemplateService.WeeklyWindowResult> windows(UUID organizationId, UUID resourceId) {
        return repository.findByResourceIdAndOrganizationId(resourceId, organizationId)
                .map(assignment -> templateService.get(organizationId, assignment.getScheduleTemplateId()).windows())
                .orElseGet(List::of);
    }

    private ResourceScheduleResult toResult(
            ResourceScheduleAssignmentEntity assignment) {
        return new ResourceScheduleResult(
                assignment.getOrganizationId(),
                assignment.getResourceId(),
                assignment.getScheduleTemplateId());
    }

    public record AssignResourceScheduleCommand(
            UUID organizationId,
            UUID venueId,
            UUID resourceId,
            UUID scheduleTemplateId,
            UUID actorUserId,
            String correlationId) {
    }

    public record ResourceScheduleResult(
            UUID organizationId,
            UUID resourceId,
            UUID scheduleTemplateId) {
    }
}
