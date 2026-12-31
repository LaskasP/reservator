package com.skouna.reservator.reservation.resource;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.UnprocessableEntityException;
import com.skouna.reservator.reservation.audit.AuditService;
import com.skouna.reservator.reservation.idempotency.IdempotencyService;
import com.skouna.reservator.reservation.policy.BookingPolicyService;
import com.skouna.reservator.reservation.schedule.ResourceScheduleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class ResourceSetupService {

    private final OrganizationService organizationService;
    private final VenueService venueService;
    private final BookableResourceService resourceService;
    private final IdempotencyService idempotencyService;
    private final AuditService auditService;
    private final BookingPolicyService bookingPolicyService;
    private final ResourceScheduleService resourceScheduleService;
    private final ResourceSportConfigurationService sportConfigurationService;

    ResourceSetupService(
            OrganizationService organizationService,
            VenueService venueService,
            BookableResourceService resourceService,
            IdempotencyService idempotencyService,
            AuditService auditService,
            BookingPolicyService bookingPolicyService,
            ResourceScheduleService resourceScheduleService,
            ResourceSportConfigurationService sportConfigurationService) {
        this.organizationService = organizationService;
        this.venueService = venueService;
        this.resourceService = resourceService;
        this.idempotencyService = idempotencyService;
        this.auditService = auditService;
        this.bookingPolicyService = bookingPolicyService;
        this.resourceScheduleService = resourceScheduleService;
        this.sportConfigurationService = sportConfigurationService;
    }

    @Transactional
    public BookableResourceService.ResourceResult createResource(
            CreateResourceCommand command) {
        organizationService.lockForAdminOperation(
                new OrganizationService.AdminOperationCommand(
                        command.organizationId(),
                        command.actorUserId()));
        venueService.get(command.organizationId(), command.venueId());
        validate(command);

        var fingerprint = fingerprint(command);
        var identity = new IdempotencyService.CommandIdentity(
                command.actorUserId(),
                command.organizationId(),
                "CREATE_BOOKABLE_RESOURCE",
                command.idempotencyKey());
        var existingResultId = idempotencyService.findResult(identity, fingerprint);
        if (existingResultId.isPresent()) {
            // The verified creation payload and saved ID reproduce the original inactive result.
            return new BookableResourceService.ResourceResult(
                    existingResultId.orElseThrow(),
                    command.organizationId(),
                    command.venueId(),
                    command.name(),
                    command.description(),
                    false);
        }

        var result = resourceService.create(
                new BookableResourceService.CreateResourceCommand(
                        command.organizationId(),
                        command.venueId(),
                        command.name(),
                        command.description()));
        idempotencyService.recordResult(identity, fingerprint, result.id());
        auditService.record(new AuditService.RecordAuditCommand(
                command.actorUserId(),
                command.organizationId(),
                "BOOKABLE_RESOURCE_CREATED",
                "BOOKABLE_RESOURCE",
                result.id(),
                command.correlationId(),
                "before=null;after={name=" + command.name() + ",active=false}"));
        return result;
    }

    @Transactional
    public ResourceActivationResult activateResource(
            ActivateResourceCommand command) {
        organizationService.lockForAdminOperation(
                new OrganizationService.AdminOperationCommand(
                        command.organizationId(),
                        command.actorUserId()));
        var fingerprint = fingerprint(command);
        var identity = new IdempotencyService.CommandIdentity(
                command.actorUserId(), command.organizationId(), "ACTIVATE_BOOKABLE_RESOURCE", command.idempotencyKey());
        return idempotencyService.execute(identity, fingerprint, ResourceActivationResult.class,
                () -> applyActivation(command));
    }

    private ResourceActivationResult applyActivation(ActivateResourceCommand command) {
        var venue = venueService.get(command.organizationId(), command.venueId());
        var resource = resourceService.lock(command.organizationId(), command.venueId(), command.resourceId());
        var errors = new ArrayList<
                UnprocessableEntityException.FieldProblem>();
        if (!bookingPolicyService.exists(command.organizationId())) {
            errors.add(new UnprocessableEntityException.FieldProblem(
                    "/bookingPolicy",
                    "REQUIRED",
                    "Organization booking policy must be configured."));
        }
        if (!resourceScheduleService.hasAssignment(
                command.organizationId(),
                command.resourceId())) {
            errors.add(new UnprocessableEntityException.FieldProblem(
                    "/scheduleTemplate",
                    "REQUIRED",
                    "A weekly schedule template must be assigned."));
        }
        if (!sportConfigurationService.hasActiveConfiguration(
                command.organizationId(),
                command.resourceId())) {
            errors.add(new UnprocessableEntityException.FieldProblem(
                    "/sportConfigurations",
                    "REQUIRED",
                    "At least one active resource-sport configuration is required."));
        }
        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException(
                    ErrorCode.RESOURCE_CONFIGURATION_INCOMPLETE,
                    "Bookable resource configuration is incomplete.",
                    errors);
        }
        var result = resourceService.activate(
                command.organizationId(),
                command.venueId(),
                command.resourceId());
        auditService.record(new AuditService.RecordAuditCommand(
                command.actorUserId(),
                command.organizationId(),
                "BOOKABLE_RESOURCE_ACTIVATED",
                "BOOKABLE_RESOURCE",
                result.id(),
                command.correlationId(),
                "before={active=" + resource.active() + "};after={active=true}"));
        return new ResourceActivationResult(
                result,
                venue.active() && result.active());
    }

    @Transactional
    public BookableResourceService.ResourceResult deactivateResource(DeactivateResourceCommand command) {
        organizationService.lockForAdminOperation(new OrganizationService.AdminOperationCommand(
                command.organizationId(), command.actorUserId()));
        var prior = resourceService.lock(command.organizationId(), command.venueId(), command.resourceId());
        if (!prior.active()) {
            return prior;
        }
        var result = resourceService.deactivate(command.organizationId(), command.venueId(), command.resourceId());
        auditService.record(new AuditService.RecordAuditCommand(
                command.actorUserId(), command.organizationId(), "BOOKABLE_RESOURCE_DEACTIVATED",
                "BOOKABLE_RESOURCE", command.resourceId(), command.correlationId(),
                "before={active=true};after={active=false}"));
        return result;
    }

    public record DeactivateResourceCommand(
            UUID organizationId,
            UUID venueId,
            UUID resourceId,
            UUID actorUserId,
            String correlationId) {
    }

    private void validate(CreateResourceCommand command) {
        if (command.name() == null || command.name().isBlank()) {
            throw new UnprocessableEntityException(
                    ErrorCode.VALIDATION_FAILED,
                    "One or more request fields are invalid.",
                    List.of(new UnprocessableEntityException.FieldProblem(
                            "/name",
                            "REQUIRED",
                            "Resource name is required.")));
        }
    }

    private String fingerprint(CreateResourceCommand command) {
        return IdempotencyService.fingerprint(
                command.venueId().toString(), command.name(), command.description());
    }

    private String fingerprint(ActivateResourceCommand command) {
        return IdempotencyService.fingerprint(
                command.venueId().toString(), command.resourceId().toString());
    }

    public record CreateResourceCommand(
            UUID organizationId,
            UUID venueId,
            UUID actorUserId,
            UUID idempotencyKey,
            String correlationId,
            String name,
            String description) {
    }

    public record ActivateResourceCommand(
            UUID organizationId,
            UUID venueId,
            UUID resourceId,
            UUID actorUserId,
            UUID idempotencyKey,
            String correlationId) {
    }

    public record ResourceActivationResult(
            BookableResourceService.ResourceResult resource,
            boolean eligibleForAvailability) {
    }
}
