package com.skouna.reservator.reservation.booking;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Customer-safe reservation snapshot. Times are UTC instants.")
public record ReservationView(
        @Schema(description = "Reservation ID", example = "cbd26999-cc15-4272-9946-b2e983f98933") UUID id,
        @Schema(description = "Physical resource ID") UUID resourceId,
        @Schema(description = "Sport ID") UUID sportId,
        @Schema(description = "Current lifecycle state", example = "HELD") String status,
        @Schema(description = "Inclusive start", example = "2027-01-11T06:00:00Z") Instant startsAt,
        @Schema(description = "Exclusive end before buffer", example = "2027-01-11T07:00:00Z") Instant endsAt,
        @Schema(description = "Captured policy mode", example = "AUTO_CONFIRM") String confirmationMode,
        @Schema(description = "Hold expiry, when applicable") Instant holdExpiresAt,
        @Schema(description = "Customer cancellation cutoff") Instant cancellationDeadline,
        @Schema(description = "Manual approval deadline, when applicable") Instant approvalDeadline,
        @Schema(description = "Venue zone at booking", example = "Europe/Athens") String zoneId,
        @Schema(description = "Independent visit outcome", example = "UNRECORDED") String attendance) {}
