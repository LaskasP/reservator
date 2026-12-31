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
@RequestMapping("/api/v1/reservations")
@Tag(name = "Reservations", description = "Hold and manage an exclusive resource interval.")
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
class ReservationController {
    private final AuthenticatedActorResolver actors;
    private final ReservationService service;
    private final ReservationLifecycle lifecycle;

    @GetMapping("/{id}")
    @Operation(summary = "Read my reservation", description = "Returns the effective status and deadlines without privileged notes.")
    @ApiResponse(responseCode = "200", description = "Current or replayed result.")
    ReservationView get(@PathVariable UUID id, JwtAuthenticationToken authentication) {
        return lifecycle.get(actors.resolveUserId(authentication), id);
    }

    @PostMapping("/{id}/complete")
    @Operation(summary = "Complete a hold", description = "Uses the confirmation policy captured when this customer placed the hold.")
    @ApiResponse(responseCode = "200", description = "Current or replayed result.")
    @ApiResponse(responseCode = "409", description = "The interval, hold, reservation state or retry key conflicts with this command.",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    ReservationView complete(@PathVariable UUID id, @RequestHeader("Idempotency-Key") UUID key,
                             @RequestHeader(value = "X-Correlation-ID", required = false) String correlation,
                             JwtAuthenticationToken authentication) {
        return lifecycle.complete(actors.resolveUserId(authentication), id, key, correlation);
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel my reservation", description = "Releases the resource before the captured cancellation deadline.")
    @ApiResponse(responseCode = "200", description = "Current or replayed result.")
    @ApiResponse(responseCode = "409", description = "The interval, hold, reservation state or retry key conflicts with this command.",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    ReservationView cancel(@PathVariable UUID id, @RequestHeader("Idempotency-Key") UUID key,
                           @RequestHeader(value = "X-Correlation-ID", required = false) String correlation,
                           JwtAuthenticationToken authentication) {
        return lifecycle.cancel(actors.resolveUserId(authentication), id, key, correlation);
    }

    @PostMapping("/holds")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Place an exclusive hold", description = "Rechecks an advertised start and duration. Retry with the same key to replay the original result.")
    @ApiResponse(responseCode = "201", description = "Created or replayed.")
    @ApiResponse(responseCode = "409", description = "The interval, hold, reservation state or retry key conflicts with this command.",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    ReservationView hold(@RequestBody BookingCommand request, @RequestHeader("Idempotency-Key") UUID key,
                         @RequestHeader(value = "X-Correlation-ID", required = false) String correlation,
                         JwtAuthenticationToken authentication) {
        return service.hold(actors.resolveUserId(authentication), key, correlation, request);
    }
}
