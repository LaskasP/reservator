package com.skouna.reservator.reservation.availability;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Schema(description = "Advisory options grouped by physical resource.")
public record VenueAvailability(
        @Schema(description = "Selected venue", example = "5fc43f93-4465-42ed-801d-ce0a9503adcd") UUID venueId,
        @Schema(description = "Selected sport", example = "00000000-0000-0000-0000-000000000001") UUID sportId,
        @Schema(description = "Resources with at least one valid option") List<Resource> resources) {
    public VenueAvailability {
        resources = List.copyOf(resources);
    }

    @Schema(description = "Valid starts on one physical resource.")
    public record Resource(
            @Schema(description = "Bookable resource", example = "79e980ef-d7ad-43a8-88eb-2a947a941f02") UUID resourceId,
            @Schema(description = "Starts in chronological order") List<Start> starts) {
        public Resource {
            starts = List.copyOf(starts);
        }
    }

    @Schema(description = "One exact offset-bearing option in the venue time zone.")
    public record Start(
            @Schema(description = "Local start with venue offset", example = "2027-01-04T08:00:00+02:00") OffsetDateTime startsAt,
            @Schema(description = "Valid customer-visible durations", example = "[60,90]") List<Integer> allowedDurationsMinutes) {
        public Start {
            allowedDurationsMinutes = List.copyOf(allowedDurationsMinutes);
        }
    }
}
