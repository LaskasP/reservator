package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.exception.ErrorCode;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Staff booking for a registered user or a guest.")
public record DirectBooking(
        @Schema(description = "Typed customer reference", allowableValues = {"USER", "GUEST"}, example = "GUEST") String reservedForType,
        @Schema(description = "Registered UUID or opaque guest reference", example = "guest-73") String reservedForId,
        @Schema(description = "Selected resource and time") BookingCommand option) {

    public DirectBooking {
        if ("USER".equals(reservedForType) && reservedForId != null) {
            reservedForId = reservedForId.toLowerCase(java.util.Locale.ROOT);
        }
    }

    void validate() {
        if (option == null || reservedForId == null || reservedForId.isBlank() || reservedForId.length() > 255
                || !("GUEST".equals(reservedForType) || "USER".equals(reservedForType))) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/", "Provide an option and a USER or GUEST reference.");
        }
        if ("USER".equals(reservedForType)) {
            try {
                if (!UUID.fromString(reservedForId).toString().equals(reservedForId)) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException ex) {
                throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/reservedForId", "Provide a registered user UUID.");
            }
        }
        option.validate();
    }
}
