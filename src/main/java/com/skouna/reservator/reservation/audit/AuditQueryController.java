package com.skouna.reservator.reservation.audit;

import com.skouna.reservator.config.security.AuthenticatedActorResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ProblemDetail;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/audit")
@Tag(name = "Organization audit", description = "Read organization audit evidence for privileged mutations.")
class AuditQueryController {

    private final AuthenticatedActorResolver actorResolver;
    private final AuditQueryService service;

    AuditQueryController(AuthenticatedActorResolver actorResolver, AuditQueryService service) {
        this.actorResolver = actorResolver;
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "List organization audit entries",
            description = "Administrators see all organization audit activity. Staff see reservation and resource-block activity. "
                    + "Results are ordered by occurrence time with a stable audit-entry ID tiebreaker.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponse(responseCode = "200", description = "The page of visible audit entries.")
    @ApiResponse(responseCode = "400", description = "A path or query parameter could not be read.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Authentication is required.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "The organization or a requested actor or target is absent or hidden.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "The time range, sort, or pagination values are invalid.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    AuditQueryDto.Response list(
            @Parameter(description = "Owning organization identifier.", example = "123e4567-e89b-12d3-a456-426614174000")
            @PathVariable UUID organizationId,
            @Parameter(description = "Inclusive start of the occurrence range.", example = "2026-07-01T00:00:00Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @Parameter(description = "Exclusive end of the occurrence range.", example = "2026-08-01T00:00:00Z")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @Parameter(description = "Internal actor identifier to filter by.", example = "123e4567-e89b-12d3-a456-426614174001")
            @RequestParam(required = false) UUID actorId,
            @Parameter(description = "Exact privileged action code.", example = "RESOURCE_BLOCK_CREATED")
            @RequestParam(required = false) String action,
            @Parameter(description = "Exact target type.", example = "RESOURCE_BLOCK")
            @RequestParam(required = false) String targetType,
            @Parameter(description = "Target identifier to filter by.", example = "123e4567-e89b-12d3-a456-426614174002")
            @RequestParam(required = false) UUID targetId,
            @Parameter(description = "Zero-based page index.", example = "0")
            @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size from 1 to 100.", example = "20")
            @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Occurrence order, either occurredAt,asc or occurredAt,desc.", example = "occurredAt,desc")
            @RequestParam(defaultValue = "occurredAt,desc") String sort,
            JwtAuthenticationToken authentication) {
        var callerId = actorResolver.resolveUserId(authentication);
        return AuditQueryDto.Response.from(service.list(new AuditQueryService.AuditQuery(
                organizationId, callerId, instant(from), instant(to), actorId, action, targetType, targetId, page, size, sort)));
    }

    private Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}

