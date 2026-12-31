package com.skouna.reservator.reservation.availability;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@Tag(name = "Availability", description = "Advisory booking options in the venue time zone.")
@SecurityRequirement(name = "bearerAuth")
class AvailabilityController {
    private final AvailabilityService service;

    AvailabilityController(AvailabilityService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/venues/{venueId}/availability")
    @Operation(summary = "Browse a venue by sport",
            description = """
                    Returns available starts and valid durations for up to 14 inclusive local dates.
                    Overnight starts belong to the day they occur. During a clock overlap, for example,
                    2027-11-07T01:30:00-04:00 and 2027-11-07T01:30:00-05:00 are distinct starts in New York.
                    Echo the exact offset when placing a hold. A hold rechecks availability.
                    """)
    VenueAvailability browse(
            @Parameter(description = "Selected venue", example = "5fc43f93-4465-42ed-801d-ce0a9503adcd")
            @PathVariable UUID venueId,
            @Parameter(description = "Global sport code", example = "padel")
            @RequestParam String sportCode,
            @Parameter(description = "First venue-local date", example = "2027-01-04")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(description = "Last venue-local date", example = "2027-01-17")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.browse(venueId, sportCode, from, to);
    }
}
