package com.skouna.reservator.reservation.policy;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.UnprocessableEntityException;
import com.skouna.reservator.reservation.audit.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class BookingPolicyService {

    private final OrganizationService organizationService;
    private final BookingPolicyRepository repository;
    private final AuditService auditService;

    BookingPolicyService(
            OrganizationService organizationService,
            BookingPolicyRepository repository,
            AuditService auditService) {
        this.organizationService = organizationService;
        this.repository = repository;
        this.auditService = auditService;
    }

    @Transactional
    public BookingPolicyResult configure(ConfigureBookingPolicyCommand command) {
        organizationService.lockForAdminOperation(
                new OrganizationService.AdminOperationCommand(
                        command.organizationId(),
                        command.actorUserId()));
        var confirmationMode = validate(command);
        var existing = repository.findById(command.organizationId());
        var before = existing.map(this::toResult).orElse(null);
        var policy = existing.orElseGet(() -> new BookingPolicyEntity(command.organizationId()));
        policy.configure(
                command.holdTtlMinutes(),
                command.minimumNoticeMinutes(),
                command.maximumAdvanceDays(),
                confirmationMode,
                command.cancellationCutoffMinutes(),
                command.approvalTimeoutMinutes());
        var after = toResult(repository.save(policy));
        auditService.record(new AuditService.RecordAuditCommand(
                command.actorUserId(),
                command.organizationId(),
                "BOOKING_POLICY_CONFIGURED",
                "BOOKING_POLICY",
                command.organizationId(),
                command.correlationId(),
                "before=" + auditSnapshot(before) + ";after=" + auditSnapshot(after)));
        return after;
    }

    private String auditSnapshot(BookingPolicyResult policy) {
        if (policy == null) {
            return "null";
        }
        return "{holdTtlMinutes=" + policy.holdTtlMinutes()
                + ",minimumNoticeMinutes=" + policy.minimumNoticeMinutes()
                + ",maximumAdvanceDays=" + policy.maximumAdvanceDays()
                + ",confirmationMode=" + policy.confirmationMode()
                + ",cancellationCutoffMinutes=" + policy.cancellationCutoffMinutes()
                + ",approvalTimeoutMinutes=" + policy.approvalTimeoutMinutes() + "}";
    }

    @Transactional(readOnly = true)
    public boolean exists(UUID organizationId) {
        return repository.existsById(organizationId);
    }

    @Transactional(readOnly = true)
    public Optional<BookingPolicyResult> find(UUID organizationId) {
        return repository.findById(organizationId).map(this::toResult);
    }

    private String validate(ConfigureBookingPolicyCommand command) {
        var errors = new ArrayList<UnprocessableEntityException.FieldProblem>();
        positive(errors, "/holdTtlMinutes", command.holdTtlMinutes());
        nonNegative(
                errors,
                "/minimumNoticeMinutes",
                command.minimumNoticeMinutes());
        positive(errors, "/maximumAdvanceDays", command.maximumAdvanceDays());
        nonNegative(
                errors,
                "/cancellationCutoffMinutes",
                command.cancellationCutoffMinutes());
        positive(
                errors,
                "/approvalTimeoutMinutes",
                command.approvalTimeoutMinutes());

        var normalizedMode = command.confirmationMode() == null
                ? null
                : command.confirmationMode().toUpperCase(Locale.ROOT);
        if (!"AUTO_CONFIRM".equals(normalizedMode)
                && !"MANUAL_APPROVAL".equals(normalizedMode)) {
            errors.add(new UnprocessableEntityException.FieldProblem(
                    "/confirmationMode",
                    "INVALID_VALUE",
                    "Confirmation mode must be AUTO_CONFIRM or MANUAL_APPROVAL."));
        }
        if (!errors.isEmpty()) {
            throw new UnprocessableEntityException(
                    ErrorCode.VALIDATION_FAILED,
                    "One or more request fields are invalid.",
                    errors);
        }
        return normalizedMode;
    }

    private void positive(
            ArrayList<UnprocessableEntityException.FieldProblem> errors,
            String pointer,
            int value) {
        if (value <= 0) {
            errors.add(new UnprocessableEntityException.FieldProblem(
                    pointer,
                    "MUST_BE_POSITIVE",
                    "Value must be positive."));
        }
    }

    private void nonNegative(
            ArrayList<UnprocessableEntityException.FieldProblem> errors,
            String pointer,
            int value) {
        if (value < 0) {
            errors.add(new UnprocessableEntityException.FieldProblem(
                    pointer,
                    "MUST_BE_NON_NEGATIVE",
                    "Value must not be negative."));
        }
    }

    private BookingPolicyResult toResult(BookingPolicyEntity policy) {
        return new BookingPolicyResult(
                policy.getOrganizationId(),
                policy.getHoldTtlMinutes(),
                policy.getMinimumNoticeMinutes(),
                policy.getMaximumAdvanceDays(),
                policy.getConfirmationMode(),
                policy.getCancellationCutoffMinutes(),
                policy.getApprovalTimeoutMinutes());
    }

    public record ConfigureBookingPolicyCommand(
            UUID organizationId,
            UUID actorUserId,
            String correlationId,
            int holdTtlMinutes,
            int minimumNoticeMinutes,
            int maximumAdvanceDays,
            String confirmationMode,
            int cancellationCutoffMinutes,
            int approvalTimeoutMinutes) {
    }

    public record BookingPolicyResult(
            UUID organizationId,
            int holdTtlMinutes,
            int minimumNoticeMinutes,
            int maximumAdvanceDays,
            String confirmationMode,
            int cancellationCutoffMinutes,
            int approvalTimeoutMinutes) {
    }
}
