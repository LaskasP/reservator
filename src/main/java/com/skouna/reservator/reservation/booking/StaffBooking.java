package com.skouna.reservator.reservation.booking;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

@Schema(description = "Privileged booking result and operational customer reference.")
public record StaffBooking(
        @Schema(description = "Reservation ID") UUID id,
        @Schema(description = "Lifecycle state", example = "CONFIRMED") String status,
        @Schema(description = "Reference type", example = "GUEST") String reservedForType,
        @Schema(description = "Opaque reference", example = "guest-73") String reservedForId) {}
