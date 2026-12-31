package com.skouna.reservator.reservation.policy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "organization_booking_policy")
class BookingPolicyEntity {

    @Id
    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "hold_ttl_minutes", nullable = false)
    private int holdTtlMinutes;

    @Column(name = "minimum_notice_minutes", nullable = false)
    private int minimumNoticeMinutes;

    @Column(name = "maximum_advance_days", nullable = false)
    private int maximumAdvanceDays;

    @Column(name = "confirmation_mode", nullable = false, length = 32)
    private String confirmationMode;

    @Column(name = "cancellation_cutoff_minutes", nullable = false)
    private int cancellationCutoffMinutes;

    @Column(name = "approval_timeout_minutes", nullable = false)
    private int approvalTimeoutMinutes;

    protected BookingPolicyEntity() {
    }

    BookingPolicyEntity(UUID organizationId) {
        this.organizationId = organizationId;
    }

    void configure(
            int holdTtlMinutes,
            int minimumNoticeMinutes,
            int maximumAdvanceDays,
            String confirmationMode,
            int cancellationCutoffMinutes,
            int approvalTimeoutMinutes) {
        this.holdTtlMinutes = holdTtlMinutes;
        this.minimumNoticeMinutes = minimumNoticeMinutes;
        this.maximumAdvanceDays = maximumAdvanceDays;
        this.confirmationMode = confirmationMode;
        this.cancellationCutoffMinutes = cancellationCutoffMinutes;
        this.approvalTimeoutMinutes = approvalTimeoutMinutes;
    }

    UUID getOrganizationId() {
        return organizationId;
    }

    int getHoldTtlMinutes() {
        return holdTtlMinutes;
    }

    int getMinimumNoticeMinutes() {
        return minimumNoticeMinutes;
    }

    int getMaximumAdvanceDays() {
        return maximumAdvanceDays;
    }

    String getConfirmationMode() {
        return confirmationMode;
    }

    int getCancellationCutoffMinutes() {
        return cancellationCutoffMinutes;
    }

    int getApprovalTimeoutMinutes() {
        return approvalTimeoutMinutes;
    }
}
