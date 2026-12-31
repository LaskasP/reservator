package com.skouna.reservator.reservation.booking;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Organization-scoped operational reservation summary.")
record OperationalReservationView(
        @Schema(description = "Reservation ID", example = "cbd26999-cc15-4272-9946-b2e983f98933") UUID id,
        @Schema(description = "Venue ID", example = "8d55ba26-9dbe-4bfc-b40b-d73fa82d083f") UUID venueId,
        @Schema(description = "Bookable resource ID", example = "3e919b06-17cc-48ec-889b-c3da796d4b17") UUID resourceId,
        @Schema(description = "Sport ID", example = "00000000-0000-0000-0000-000000000001") UUID sportId,
        @Schema(description = "Customer reference type", example = "USER") String reservedForType,
        @Schema(description = "Opaque customer reference ID", example = "guest-104198") String reservedForId,
        @Schema(description = "Internal ID of the actor who created the reservation",
                example = "3febb2eb-f160-449c-bd1f-37ce7981ebc3") UUID createdByUserId,
        @Schema(description = "Inclusive reservation start", example = "2027-01-11T06:00:00Z") OffsetDateTime startsAt,
        @Schema(description = "Exclusive customer-visible end", example = "2027-01-11T07:00:00Z") OffsetDateTime endsAt,
        @Schema(description = "Venue time zone at booking", example = "Europe/Athens") String zoneId,
        @Schema(description = "Effective reservation lifecycle status at query time", example = "PENDING_APPROVAL") String status,
        @Schema(description = "Current attendance outcome", example = "UNRECORDED") String attendance,
        @Schema(description = "Expiry instant for a hold", example = "2027-01-04T05:40:00Z") OffsetDateTime holdExpiresAt,
        @Schema(description = "Deadline for a manual approval", example = "2027-01-04T06:00:00Z") OffsetDateTime approvalDeadline) {
}
