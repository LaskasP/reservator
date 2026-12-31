package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.exception.ErrorCode;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Set;

@Schema(description = "Structured staff decision. Notes are privileged.")
public record DecisionReason(
        @Schema(description = "Platform reason code", example = "CUSTOMER_REQUEST") String reasonCode,
        @Schema(description = "Optional staff-only context", example = "Customer called the front desk.") String note) {
    void validate() {
        if (reasonCode == null || !Set.of("CUSTOMER_REQUEST", "VENUE_CLOSED", "MAINTENANCE", "OTHER").contains(reasonCode)) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/reasonCode", "Choose a supported reason.");
        }
        if (note != null && note.length() > 1000) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/note", "Limit the note to 1000 characters.");
        }
    }
}
