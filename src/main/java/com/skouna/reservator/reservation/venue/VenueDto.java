package com.skouna.reservator.reservation.venue;

import com.skouna.reservator.catalog.venue.VenueService;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.util.UUID;

final class VenueDto {

    private VenueDto() {
    }

    @Schema(name = "CreateVenueRequest", description = "Venue location and initial lifecycle state.")
    record CreateRequest(
            @Schema(description = "Venue display name.", example = "Athens Central")
            String name,
            @Schema(description = "Structured postal address.")
            Address address,
            @Schema(description = "Latitude in decimal degrees.", example = "37.9838")
            BigDecimal latitude,
            @Schema(description = "Longitude in decimal degrees.", example = "23.7275")
            BigDecimal longitude,
            @Schema(description = "IANA time-zone identifier.", example = "Europe/Athens")
            String timeZone,
            @Schema(description = "Whether the venue is active.", example = "false")
            boolean active) {
    }

    @Schema(name = "SetVenueActiveRequest", description = "Requested venue lifecycle state.")
    record SetActiveRequest(
            @Schema(description = "Whether the venue should be active.", example = "false")
            Boolean active) {
    }

    @Schema(name = "CorrectVenueTimeZoneRequest", description = "Replacement IANA time zone for an inactive venue.")
    record CorrectTimeZoneRequest(
            @Schema(description = "Recognized IANA time-zone identifier.", example = "Europe/Rome")
            String timeZone) {
    }

    @Schema(name = "VenueAddress", description = "Structured venue address.")
    record Address(
            @Schema(description = "Primary street address.", example = "1 Ermou Street")
            String line1,
            @Schema(description = "Optional secondary address.", example = "Floor 2")
            String line2,
            @Schema(description = "City or locality.", example = "Athens")
            String city,
            @Schema(description = "Region or administrative area.", example = "Attica")
            String region,
            @Schema(description = "Postal code.", example = "10563")
            String postalCode,
            @Schema(description = "ISO 3166-1 alpha-2 country code.", example = "GR")
            String countryCode) {
    }

    @Schema(name = "VenueResponse", description = "Organization-scoped venue.")
    record Response(
            @Schema(description = "Opaque venue identifier.", example = "d0715e72-36f4-4af4-8c17-bb86a8ca22b5")
            UUID id,
            @Schema(description = "Owning organization identifier.", example = "806bdd0c-561b-4fc5-b9c8-1ed04f2fb856")
            UUID organizationId,
            @Schema(description = "Venue display name.", example = "Athens Central")
            String name,
            @Schema(description = "Structured postal address.")
            Address address,
            @Schema(description = "Latitude in decimal degrees.", example = "37.9838")
            BigDecimal latitude,
            @Schema(description = "Longitude in decimal degrees.", example = "23.7275")
            BigDecimal longitude,
            @Schema(description = "IANA time-zone identifier.", example = "Europe/Athens")
            String timeZone,
            @Schema(description = "Whether the venue is active.", example = "false")
            boolean active) {

        static Response from(VenueService.VenueResult result) {
            return new Response(
                    result.id(),
                    result.organizationId(),
                    result.name(),
                    new Address(
                            result.address().line1(),
                            result.address().line2(),
                            result.address().city(),
                            result.address().region(),
                            result.address().postalCode(),
                            result.address().countryCode()),
                    result.latitude(),
                    result.longitude(),
                    result.timeZone(),
                    result.active());
        }
    }
}
