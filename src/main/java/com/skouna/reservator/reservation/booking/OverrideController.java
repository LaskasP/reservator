package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.config.security.AuthenticatedActorResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.ProblemDetail;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}")
@Tag(name = "Dated hours", description = "Admin replacements for a venue-local date.")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "400", description = "Malformed request or missing required header.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "401", description = "Authentication required.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "404", description = "Target is missing or inaccessible.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "422", description = "Request violates field or scheduling rules.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@RequiredArgsConstructor
class OverrideController {
    private final OverrideService service;
    private final AuthenticatedActorResolver actors;

    @PutMapping({"/overrides/{date}", "/sports/{sportId}/overrides/{date}"})
    @Operation(summary = "Replace dated hours", description = "Supply a sport UUID for a narrower change. Use preview=true to inspect affected bookings without applying the change.")
    @ApiResponse(responseCode = "200", description = "Current or replayed result.")
    OverrideService.Impact replace(@PathVariable("organizationId") UUID org, @PathVariable("venueId") UUID venue, @PathVariable("resourceId") UUID resource,
                                   @PathVariable(value = "sportId", required = false) UUID sport, @PathVariable LocalDate date,
                                   @RequestParam(defaultValue = "false") boolean preview,
                                   @RequestBody OverrideService.Replacement request,
                                   @RequestHeader(value = "X-Correlation-ID", required = false) String correlation,
                                   JwtAuthenticationToken authentication) {
        return service.replace(org, venue, resource, sport, date, request, preview,
                actors.resolveUserId(authentication), correlation);
    }
}
