package com.skouna.reservator.reservation.schedule;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.ResourceNotFoundException;
import com.skouna.reservator.exception.UnprocessableEntityException;
import com.skouna.reservator.reservation.audit.AuditService;
import com.skouna.reservator.reservation.idempotency.IdempotencyService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class ScheduleTemplateService {

    private final OrganizationService organizationService;
    private final ScheduleTemplateRepository templateRepository;
    private final ScheduleWindowRepository windowRepository;
    private final IdempotencyService idempotencyService;
    private final AuditService auditService;

    ScheduleTemplateService(
            OrganizationService organizationService,
            ScheduleTemplateRepository templateRepository,
            ScheduleWindowRepository windowRepository,
            IdempotencyService idempotencyService,
            AuditService auditService) {
        this.organizationService = organizationService;
        this.templateRepository = templateRepository;
        this.windowRepository = windowRepository;
        this.idempotencyService = idempotencyService;
        this.auditService = auditService;
    }

    @Transactional
    public ScheduleTemplateResult create(CreateScheduleTemplateCommand command) {
        organizationService.lockForAdminOperation(
                new OrganizationService.AdminOperationCommand(
                        command.organizationId(),
                        command.actorUserId()));
        validate(command);
        var fingerprint = fingerprint(command);
        var identity = new IdempotencyService.CommandIdentity(
                command.actorUserId(),
                command.organizationId(),
                "CREATE_SCHEDULE_TEMPLATE",
                command.idempotencyKey());
        var existingResultId = idempotencyService.findResult(identity, fingerprint);
        if (existingResultId.isPresent()) {
            return get(
                    command.organizationId(),
                    existingResultId.orElseThrow());
        }

        var template = templateRepository.save(
                new ScheduleTemplateEntity(command.organizationId(), command.name()));
        var windows = command.windows().stream()
                .map(window -> new ScheduleWindowEntity(
                        command.organizationId(),
                        template.getId(),
                        window.dayOfWeek(),
                        window.startTime(),
                        window.endTime(),
                        window.endDayOffset()))
                .toList();
        windowRepository.saveAll(windows);
        idempotencyService.recordResult(
                identity,
                fingerprint,
                template.getId());
        auditService.record(new AuditService.RecordAuditCommand(
                command.actorUserId(),
                command.organizationId(),
                "SCHEDULE_TEMPLATE_CREATED",
                "SCHEDULE_TEMPLATE",
                template.getId(),
                command.correlationId(),
                "before=null;after={name=" + command.name()
                        + ",windowCount=" + windows.size() + "}"));
        return get(command.organizationId(), template.getId());
    }

    @Transactional(readOnly = true)
    public ScheduleTemplateResult get(UUID organizationId, UUID templateId) {
        var template = templateRepository
                .findByIdAndOrganizationId(templateId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        ErrorCode.RESOURCE_NOT_FOUND,
                        "Schedule template not found: " + templateId));
        var windows = windowRepository
                .findByOrganizationIdAndScheduleTemplateIdOrderByDayOfWeekAscStartTimeAsc(
                        organizationId,
                        templateId)
                .stream()
                .map(this::toResult)
                .toList();
        return new ScheduleTemplateResult(
                template.getId(),
                template.getOrganizationId(),
                template.getName(),
                windows);
    }

    private void validate(CreateScheduleTemplateCommand command) {
        var errors = new ArrayList<UnprocessableEntityException.FieldProblem>();
        if (command.name() == null || command.name().isBlank()) {
            errors.add(problem(
                    "/name",
                    "REQUIRED",
                    "Schedule template name is required."));
        }
        if (command.windows() == null || command.windows().isEmpty()) {
            errors.add(problem(
                    "/windows",
                    "REQUIRED",
                    "At least one weekly window is required."));
        } else {
            collectWindowErrors(errors, command.windows());
        }
        throwIfInvalid(errors);
    }

    static void validateReplacementWindows(List<WeeklyWindowCommand> windows) {
        var errors = new ArrayList<UnprocessableEntityException.FieldProblem>();
        if (windows == null) {
            errors.add(problem("/windows", "REQUIRED", "Schedule override windows are required."));
        } else {
            collectWindowErrors(errors, windows);
        }
        throwIfInvalid(errors);
    }

    private static void collectWindowErrors(
            List<UnprocessableEntityException.FieldProblem> errors, List<WeeklyWindowCommand> windows) {
        for (var index = 0; index < windows.size(); index++) {
            validateWindow(errors, index, windows.get(index));
        }
        if (errors.isEmpty() && hasOverlappingWindows(windows)) {
            errors.add(problem("/windows", "OVERLAPPING_WINDOWS", "Weekly windows must not overlap."));
        }
    }

    private static void throwIfInvalid(List<UnprocessableEntityException.FieldProblem> errors) {
        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException(
                    ErrorCode.VALIDATION_FAILED,
                    "One or more request fields are invalid.",
                    errors);
        }
    }

    private static void validateWindow(
            List<UnprocessableEntityException.FieldProblem> errors,
            int index,
            WeeklyWindowCommand window) {
        var pointer = "/windows/" + index;
        if (window == null) {
            errors.add(problem(pointer, "REQUIRED", "Schedule window is required."));
            return;
        }
        if (window.dayOfWeek() == null) {
            errors.add(problem(
                    pointer + "/dayOfWeek",
                    "REQUIRED",
                    "Day of week is required."));
        }
        if (window.startTime() == null) {
            errors.add(problem(
                    pointer + "/startTime",
                    "REQUIRED",
                    "Start time is required."));
        }
        if (window.endTime() == null) {
            errors.add(problem(
                    pointer + "/endTime",
                    "REQUIRED",
                    "End time is required."));
        }
        if (window.endDayOffset() < 0 || window.endDayOffset() > 1) {
            errors.add(problem(
                    pointer + "/endDayOffset",
                    "INVALID_VALUE",
                    "End-day offset must be 0 or 1."));
        }
        if (window.startTime() != null
                && window.endTime() != null
                && window.endDayOffset() == 0
                && !window.startTime().isBefore(window.endTime())) {
            errors.add(problem(
                    pointer,
                    "INVALID_WINDOW",
                    "A same-day window must end after it starts."));
        }
    }

    private static UnprocessableEntityException.FieldProblem problem(
            String pointer,
            String code,
            String detail) {
        return new UnprocessableEntityException.FieldProblem(pointer, code, detail);
    }

    private static boolean hasOverlappingWindows(List<WeeklyWindowCommand> windows) {
        var secondsPerWeek = 7 * 24 * 60 * 60;
        var intervals = new ArrayList<WeeklyInterval>();
        for (var window : windows) {
            var dayStart = (window.dayOfWeek().getValue() - 1) * 24 * 60 * 60;
            var start = dayStart + window.startTime().toSecondOfDay();
            var end = dayStart
                    + window.endTime().toSecondOfDay()
                    + window.endDayOffset() * 24 * 60 * 60;
            if (end <= secondsPerWeek) {
                intervals.add(new WeeklyInterval(start, end));
            } else {
                intervals.add(new WeeklyInterval(start, secondsPerWeek));
                intervals.add(new WeeklyInterval(0, end - secondsPerWeek));
            }
        }
        intervals.sort(Comparator.comparingInt(WeeklyInterval::start));
        for (var index = 1; index < intervals.size(); index++) {
            if (intervals.get(index).start() < intervals.get(index - 1).end()) {
                return true;
            }
        }
        return false;
    }

    private WeeklyWindowResult toResult(ScheduleWindowEntity window) {
        return new WeeklyWindowResult(
                window.getDayOfWeek(),
                window.getStartTime(),
                window.getEndTime(),
                window.getEndDayOffset());
    }

    private String fingerprint(CreateScheduleTemplateCommand command) {
        var fields = new ArrayList<String>();
        fields.add(command.name());
        for (var window : command.windows()) {
            fields.add(window.dayOfWeek().name());
            fields.add(window.startTime().toString());
            fields.add(window.endTime().toString());
            fields.add(Integer.toString(window.endDayOffset()));
        }
        return IdempotencyService.fingerprint(fields.toArray(String[]::new));
    }

    public record CreateScheduleTemplateCommand(
            UUID organizationId,
            UUID actorUserId,
            UUID idempotencyKey,
            String correlationId,
            String name,
            List<WeeklyWindowCommand> windows) {
        public CreateScheduleTemplateCommand {
            if (windows != null) {
                windows = windows.stream().toList();
            }
        }
    }

    public record WeeklyWindowCommand(
            DayOfWeek dayOfWeek,
            LocalTime startTime,
            LocalTime endTime,
            int endDayOffset) {
    }

    public record ScheduleTemplateResult(
            UUID id,
            UUID organizationId,
            String name,
            List<WeeklyWindowResult> windows) {
        public ScheduleTemplateResult {
            windows = List.copyOf(windows);
        }
    }

    public record WeeklyWindowResult(
            DayOfWeek dayOfWeek,
            LocalTime startTime,
            LocalTime endTime,
            int endDayOffset) {
    }

    private record WeeklyInterval(int start, int end) {
    }
}
