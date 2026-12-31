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
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/reservations")
@Tag(name = "Staff reservations", description = "Organization-scoped bookings and decisions.")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "400", description = "Malformed request or missing required header.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "401", description = "Authentication required.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "404", description = "Target is missing or inaccessible.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "409", description = "Conflicting occupancy, lifecycle state or idempotency key.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "422", description = "Request violates field or scheduling rules.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@RequiredArgsConstructor
class StaffBookingController {
    private final AuthenticatedActorResolver actors;
    private final ReservationService bookings;
    private final ReservationLifecycle lifecycle;

    @PostMapping("/direct")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Book directly", description = "Creates a confirmed booking while enforcing schedule and occupancy.")
    @ApiResponse(responseCode = "201", description = "Created or replayed.")
    StaffBooking direct(@PathVariable("organizationId") UUID org, @RequestBody DirectBooking request,
                        @RequestHeader("Idempotency-Key") UUID key,
                        @RequestHeader(value = "X-Correlation-ID", required = false) String correlation,
                        JwtAuthenticationToken authentication) {
        return bookings.direct(org, actors.resolveUserId(authentication), key, correlation, request);
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve a pending reservation", description = "Confirms an active request before its approval deadline.")
    @ApiResponse(responseCode = "200", description = "Current or replayed result.")
    ReservationView approve(@PathVariable("organizationId") UUID org, @PathVariable UUID id,
                            @RequestHeader("Idempotency-Key") UUID key,
                            @RequestHeader(value = "X-Correlation-ID", required = false) String correlation,
                            JwtAuthenticationToken authentication) {
        return lifecycle.decide(org, actors.resolveUserId(authentication), id, key, correlation, "CONFIRMED", null);
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject a pending reservation", description = "Releases a pending request and records a structured reason.")
    @ApiResponse(responseCode = "200", description = "Current or replayed result.")
    ReservationView reject(@PathVariable("organizationId") UUID org, @PathVariable UUID id, @RequestBody DecisionReason reason,
                           @RequestHeader("Idempotency-Key") UUID key,
                           @RequestHeader(value = "X-Correlation-ID", required = false) String correlation,
                           JwtAuthenticationToken authentication) {
        return lifecycle.decide(org, actors.resolveUserId(authentication), id, key, correlation, "REJECTED", reason);
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel an organization reservation", description = "A staff reason is mandatory, including after the customer cutoff.")
    @ApiResponse(responseCode = "200", description = "Current or replayed result.")
    ReservationView cancel(@PathVariable("organizationId") UUID org, @PathVariable UUID id, @RequestBody DecisionReason reason,
                           @RequestHeader("Idempotency-Key") UUID key,
                           @RequestHeader(value = "X-Correlation-ID", required = false) String correlation,
                           JwtAuthenticationToken authentication) {
        return lifecycle.decide(org, actors.resolveUserId(authentication), id, key, correlation, "CANCELLED", reason);
    }
}
