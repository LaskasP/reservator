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
@RequestMapping("/api/v1/organizations/{organizationId}/venues/{venueId}")
@Tag(name = "Blocks", description = "Physical closures for all sports on a resource or venue.")
@SecurityRequirement(name = "bearerAuth")
@ApiResponse(responseCode = "400", description = "Malformed request or missing required header.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "401", description = "Authentication required.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "404", description = "Target is missing or inaccessible.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "409", description = "An overlapping reservation or a reused idempotency key prevents this block.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@ApiResponse(responseCode = "422", description = "Request violates field or scheduling rules.",
        content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
@RequiredArgsConstructor
class BlockController {
    private final BlockService service;
    private final AuthenticatedActorResolver actors;

    @PostMapping({"/blocks", "/resources/{resourceId}/blocks"})
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Block a resource or venue", description = "Only admins may close an entire venue. Overlap conflicts identify reservations for authorized staff.")
    @ApiResponse(responseCode = "201", description = "Created or replayed.")
    BlockService.Result create(@PathVariable("organizationId") UUID org, @PathVariable("venueId") UUID venue,
                               @PathVariable(value = "resourceId", required = false) UUID resource,
                               @RequestBody BlockService.Request request,
                               @RequestHeader("Idempotency-Key") UUID key,
                               @RequestHeader(value = "X-Correlation-ID", required = false) String correlation,
                               JwtAuthenticationToken authentication) {
        return service.create(org, venue, resource, actors.resolveUserId(authentication), key, correlation, request);
    }
}
