package com.skouna.reservator.reservation.policy;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

final class BookingPolicyDto {

    private BookingPolicyDto() {
    }

    @Schema(
            name = "ConfigureBookingPolicyRequest",
            description = "Organization-wide rules applied when new holds and reservations are created.")
    record ConfigureRequest(
            @Schema(description = "Hold lifetime in minutes.", example = "10")
            int holdTtlMinutes,
            @Schema(description = "Minimum customer booking notice in minutes.", example = "60")
            int minimumNoticeMinutes,
            @Schema(description = "Maximum booking horizon in days.", example = "30")
            int maximumAdvanceDays,
            @Schema(description = "AUTO_CONFIRM or MANUAL_APPROVAL.", example = "AUTO_CONFIRM")
            String confirmationMode,
            @Schema(description = "Customer cancellation cutoff in minutes before start.", example = "120")
            int cancellationCutoffMinutes,
            @Schema(description = "Manual approval timeout in minutes.", example = "30")
            int approvalTimeoutMinutes) {
    }

    @Schema(
            name = "BookingPolicyResponse",
            description = "Persisted organization-wide booking policy.")
    record Response(
            @Schema(description = "Owning organization identifier.")
            UUID organizationId,
            @Schema(description = "Hold lifetime in minutes.")
            int holdTtlMinutes,
            @Schema(description = "Minimum customer booking notice in minutes.")
            int minimumNoticeMinutes,
            @Schema(description = "Maximum booking horizon in days.")
            int maximumAdvanceDays,
            @Schema(description = "Confirmation workflow.")
            String confirmationMode,
            @Schema(description = "Customer cancellation cutoff in minutes before start.")
            int cancellationCutoffMinutes,
            @Schema(description = "Manual approval timeout in minutes.")
            int approvalTimeoutMinutes) {

        static Response from(BookingPolicyService.BookingPolicyResult result) {
            return new Response(
                    result.organizationId(),
                    result.holdTtlMinutes(),
                    result.minimumNoticeMinutes(),
                    result.maximumAdvanceDays(),
                    result.confirmationMode(),
                    result.cancellationCutoffMinutes(),
                    result.approvalTimeoutMinutes());
        }
    }
}
