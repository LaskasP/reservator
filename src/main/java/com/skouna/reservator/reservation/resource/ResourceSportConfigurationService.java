package com.skouna.reservator.reservation.resource;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.catalog.sport.SportService;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.UnprocessableEntityException;
import com.skouna.reservator.reservation.audit.AuditService;
import com.skouna.reservator.reservation.schedule.ScheduleTemplateService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;

@Service
public class ResourceSportConfigurationService {

    private final OrganizationService organizationService;
    private final VenueService venueService;
    private final BookableResourceService resourceService;
    private final SportService sportService;
    private final ResourceSportConfigurationRepository configurationRepository;
    private final ResourceSportDurationRepository durationRepository;
    private final AuditService auditService;
    private final ScheduleTemplateService scheduleTemplateService;

    ResourceSportConfigurationService(
            OrganizationService organizationService,
            VenueService venueService,
            BookableResourceService resourceService,
            SportService sportService,
            ResourceSportConfigurationRepository configurationRepository,
            ResourceSportDurationRepository durationRepository,
            AuditService auditService,
            ScheduleTemplateService scheduleTemplateService) {
        this.organizationService = organizationService;
        this.venueService = venueService;
        this.resourceService = resourceService;
        this.sportService = sportService;
        this.configurationRepository = configurationRepository;
        this.durationRepository = durationRepository;
        this.auditService = auditService;
        this.scheduleTemplateService = scheduleTemplateService;
    }

    @Transactional
    public ResourceSportConfigurationResult configure(
            ConfigureResourceSportCommand command) {
        organizationService.lockForAdminOperation(
                new OrganizationService.AdminOperationCommand(
                        command.organizationId(),
                        command.actorUserId()));
        venueService.get(command.organizationId(), command.venueId());
        resourceService.lock(
                command.organizationId(),
                command.venueId(),
                command.resourceId());
        var sport = sportService.getActiveByCode(command.sportCode());
        var durations = validate(command);
        if (command.scheduleTemplateId() != null) {
            scheduleTemplateService.get(command.organizationId(), command.scheduleTemplateId());
        }

        var existing = configurationRepository.findByOrganizationIdAndResourceIdAndSportId(
                command.organizationId(), command.resourceId(), sport.id());
        var before = existing.map(configuration -> toResult(configuration, sport.code(), durationsFor(configuration)))
                .orElse(null);
        var configuration = existing.orElseGet(() -> new ResourceSportConfigurationEntity(
                command.organizationId(), command.resourceId(), sport.id()));
        configuration.configure(
                command.startIntervalMinutes(),
                command.postBookingBufferMinutes(),
                command.scheduleTemplateId());
        var saved = configurationRepository.saveAndFlush(configuration);
        durationRepository.deleteByOrganizationIdAndConfigurationId(
                command.organizationId(),
                saved.getId());
        durationRepository.flush();
        durationRepository.saveAll(durations.stream()
                .map(duration -> new ResourceSportDurationEntity(
                        command.organizationId(),
                        saved.getId(),
                        duration))
                .toList());
        var after = toResult(saved, sport.code(), durations);
        auditService.record(new AuditService.RecordAuditCommand(
                command.actorUserId(),
                command.organizationId(),
                "RESOURCE_SPORT_CONFIGURED",
                "RESOURCE_SPORT_CONFIGURATION",
                saved.getId(),
                command.correlationId(),
                "before=" + auditSnapshot(before) + ";after=" + auditSnapshot(after)));
        return after;
    }

    @Transactional(readOnly = true)
    public Optional<ResourceSportConfigurationResult> findActive(
            UUID organizationId,
            UUID resourceId,
            SportService.SportResult sport) {
        if (!sport.active()) {
            return Optional.empty();
        }
        return configurationRepository
                .findByOrganizationIdAndResourceIdAndSportId(organizationId, resourceId, sport.id())
                .filter(ResourceSportConfigurationEntity::isActive)
                .map(configuration -> toResult(configuration, sport.code(), durationsFor(configuration)));
    }

    @Transactional(readOnly = true)
    public boolean hasActiveConfiguration(UUID organizationId, UUID resourceId) {
        return configurationRepository
                .existsByOrganizationIdAndResourceIdAndActiveTrue(
                        organizationId,
                        resourceId);
    }

    @Transactional(readOnly = true)
    public boolean supportsActiveSport(
            UUID organizationId,
            UUID resourceId,
            String sportCode) {
        var sport = sportService.getActiveByCode(sportCode);
        return configurationRepository
                .existsByOrganizationIdAndResourceIdAndSportIdAndActiveTrue(
                        organizationId,
                        resourceId,
                        sport.id());
    }

    private List<Integer> durationsFor(ResourceSportConfigurationEntity configuration) {
        return durationRepository.findByOrganizationIdAndConfigurationIdOrderByDurationMinutesAsc(
                        configuration.getOrganizationId(), configuration.getId())
                .stream()
                .map(ResourceSportDurationEntity::getDurationMinutes)
                .toList();
    }

    private String auditSnapshot(ResourceSportConfigurationResult configuration) {
        if (configuration == null) {
            return "null";
        }
        return "{sportCode=" + configuration.sportCode()
                + ",allowedDurationsMinutes=" + configuration.allowedDurationsMinutes()
                + ",startIntervalMinutes=" + configuration.startIntervalMinutes()
                + ",postBookingBufferMinutes=" + configuration.postBookingBufferMinutes()
                + ",scheduleTemplateId=" + configuration.scheduleTemplateId()
                + ",active=" + configuration.active() + "}";
    }

    private List<Integer> validate(ConfigureResourceSportCommand command) {
        var errors = new ArrayList<UnprocessableEntityException.FieldProblem>();
        var durations = new TreeSet<Integer>();
        if (command.allowedDurationsMinutes() == null
                || command.allowedDurationsMinutes().isEmpty()) {
            errors.add(problem(
                    "/allowedDurationsMinutes",
                    "REQUIRED",
                    "At least one allowed duration is required."));
        } else {
            for (var duration : command.allowedDurationsMinutes()) {
                if (duration == null || duration <= 0) {
                    errors.add(problem(
                            "/allowedDurationsMinutes",
                            "MUST_BE_POSITIVE",
                            "Every allowed duration must be positive."));
                    break;
                }
                if (!durations.add(duration)) {
                    errors.add(problem(
                            "/allowedDurationsMinutes",
                            "DUPLICATE_VALUE",
                            "Allowed durations must be unique."));
                    break;
                }
            }
        }
        if (command.startIntervalMinutes() <= 0) {
            errors.add(problem(
                    "/startIntervalMinutes",
                    "MUST_BE_POSITIVE",
                    "Start interval must be positive."));
        }
        if (command.postBookingBufferMinutes() < 0) {
            errors.add(problem(
                    "/postBookingBufferMinutes",
                    "MUST_BE_NON_NEGATIVE",
                    "Post-booking buffer must not be negative."));
        }
        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException(
                    ErrorCode.VALIDATION_FAILED,
                    "One or more request fields are invalid.",
                    errors);
        }
        return List.copyOf(durations);
    }

    private UnprocessableEntityException.FieldProblem problem(
            String pointer,
            String code,
            String detail) {
        return new UnprocessableEntityException.FieldProblem(pointer, code, detail);
    }

    private ResourceSportConfigurationResult toResult(
            ResourceSportConfigurationEntity configuration,
            String sportCode,
            List<Integer> durations) {
        return new ResourceSportConfigurationResult(
                configuration.getId(),
                configuration.getOrganizationId(),
                configuration.getResourceId(),
                sportCode,
                durations,
                configuration.getStartIntervalMinutes(),
                configuration.getPostBookingBufferMinutes(),
                configuration.isActive(),
                configuration.getScheduleTemplateId());
    }

    public record ConfigureResourceSportCommand(
            UUID organizationId,
            UUID venueId,
            UUID resourceId,
            String sportCode,
            UUID actorUserId,
            String correlationId,
            List<Integer> allowedDurationsMinutes,
            int startIntervalMinutes,
            int postBookingBufferMinutes,
            UUID scheduleTemplateId) {
        public ConfigureResourceSportCommand(
                UUID organizationId,
                UUID venueId,
                UUID resourceId,
                String sportCode,
                UUID actorUserId,
                String correlationId,
                List<Integer> allowedDurationsMinutes,
                int startIntervalMinutes,
                int postBookingBufferMinutes) {
            this(organizationId, venueId, resourceId, sportCode, actorUserId, correlationId,
                    allowedDurationsMinutes, startIntervalMinutes, postBookingBufferMinutes, null);
        }

        public ConfigureResourceSportCommand {
            if (allowedDurationsMinutes != null) {
                // Preserve null elements for field-level validation.
                allowedDurationsMinutes = allowedDurationsMinutes.stream().toList();
            }
        }
    }

    public record ResourceSportConfigurationResult(
            UUID id,
            UUID organizationId,
            UUID resourceId,
            String sportCode,
            List<Integer> allowedDurationsMinutes,
            int startIntervalMinutes,
            int postBookingBufferMinutes,
            boolean active,
            UUID scheduleTemplateId) {
        public ResourceSportConfigurationResult(
                UUID id,
                UUID organizationId,
                UUID resourceId,
                String sportCode,
                List<Integer> allowedDurationsMinutes,
                int startIntervalMinutes,
                int postBookingBufferMinutes,
                boolean active) {
            this(id, organizationId, resourceId, sportCode, allowedDurationsMinutes,
                    startIntervalMinutes, postBookingBufferMinutes, active, null);
        }

        public ResourceSportConfigurationResult {
            allowedDurationsMinutes = List.copyOf(allowedDurationsMinutes);
        }
    }
}
