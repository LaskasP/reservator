package com.skouna.reservator.reservation.schedule;

import com.skouna.reservator.config.security.AuthenticatedActorResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping(
        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/schedule")
@Tag(
        name = "Resource schedules",
        description = "Attach reusable recurring schedules to bookable resources.")
class ResourceScheduleController {

    private final AuthenticatedActorResolver actorResolver;
    private final ResourceScheduleService scheduleService;

    ResourceScheduleController(
            AuthenticatedActorResolver actorResolver,
            ResourceScheduleService scheduleService) {
        this.actorResolver = actorResolver;
        this.scheduleService = scheduleService;
    }

    @PutMapping
    @Operation(
            summary = "Assign a recurring resource schedule",
            description = "Creates or replaces the naturally idempotent organization-scoped schedule assignment and writes audit evidence.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Schedule template assigned to the resource.",
                    content = @Content(schema = @Schema(
                            implementation = ResourceScheduleDto.Response.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = "Malformed request.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "401",
                    description = "Missing or invalid bearer token.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = "Organization, venue, resource, or template is absent or hidden by tenant isolation.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    ResourceScheduleDto.Response assign(
            @Parameter(description = "Owning organization identifier.")
            @PathVariable UUID organizationId,
            @Parameter(description = "Owning venue identifier.")
            @PathVariable UUID venueId,
            @Parameter(description = "Bookable resource identifier.")
            @PathVariable UUID resourceId,
            @Parameter(description = "Optional request correlation identifier.")
            @RequestHeader(value = "X-Correlation-ID", required = false)
            String correlationId,
            @RequestBody ResourceScheduleDto.AssignRequest request,
            JwtAuthenticationToken authentication) {
        var actorUserId = actorResolver.resolveUserId(authentication);
        return ResourceScheduleDto.Response.from(scheduleService.assign(
                new ResourceScheduleService.AssignResourceScheduleCommand(
                        organizationId,
                        venueId,
                        resourceId,
                        request.scheduleTemplateId(),
                        actorUserId,
                        correlationId)));
    }
}
