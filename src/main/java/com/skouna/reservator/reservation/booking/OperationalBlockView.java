package com.skouna.reservator.reservation.booking;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "A venue block or resource block visible to organization operators.")
record OperationalBlockView(
        @Schema(description = "Block ID", example = "cbd26999-cc15-4272-9946-b2e983f98933") UUID id,
        @Schema(description = "Venue ID", example = "8d55ba26-9dbe-4bfc-b40b-d73fa82d083f") UUID venueId,
        @Schema(description = "Bookable resource ID for resource blocks",
                example = "3e919b06-17cc-48ec-889b-c3da796d4b17") UUID resourceId,
        @Schema(description = "Scope of the block", example = "VENUE") String scope,
        @Schema(description = "Inclusive block start", example = "2027-01-11T06:00:00Z") OffsetDateTime startsAt,
        @Schema(description = "Exclusive block end", example = "2027-01-11T07:00:00Z") OffsetDateTime endsAt,
        @Schema(description = "Operational reason for the block", example = "Maintenance") String reason) {
}
