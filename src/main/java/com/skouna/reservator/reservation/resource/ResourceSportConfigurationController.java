package com.skouna.reservator.reservation.resource;

import com.skouna.reservator.config.security.AuthenticatedActorResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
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
        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/sports/{sportCode}")
@Tag(
        name = "Resource sports",
        description = "Enable platform-managed global sports with resource-specific booking rules.")
class ResourceSportConfigurationController {

    private final AuthenticatedActorResolver actorResolver;
    private final ResourceSportConfigurationService configurationService;

    ResourceSportConfigurationController(
            AuthenticatedActorResolver actorResolver,
            ResourceSportConfigurationService configurationService) {
        this.actorResolver = actorResolver;
        this.configurationService = configurationService;
    }

    @PutMapping
    @Operation(
            summary = "Enable a global Sport for a resource",
            description = "Creates or replaces the naturally idempotent booking configuration for an existing active platform-managed Sport. Omit scheduleTemplateId or send null to clear the recurring sport restriction.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Resource-sport configuration enabled.",
                    content = @Content(schema = @Schema(
                            implementation = ResourceSportConfigurationDto.Response.class))),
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
                    description = "Organization, venue, resource, global Sport, or schedule template is absent or hidden.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "422",
                    description = "Durations, start interval, or post-booking buffer are invalid.",
                    content = @Content(
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(value = """
                                    {"status":422,"code":"VALIDATION_FAILED","errors":[{"pointer":"/allowedDurationsMinutes","code":"MUST_BE_POSITIVE","detail":"Every allowed duration must be positive."}]}
                                    """)))
    })
    ResourceSportConfigurationDto.Response configure(
            @Parameter(description = "Owning organization identifier.")
            @PathVariable UUID organizationId,
            @Parameter(description = "Owning venue identifier.")
            @PathVariable UUID venueId,
            @Parameter(description = "Bookable resource identifier.")
            @PathVariable UUID resourceId,
            @Parameter(description = "Stable global Sport code.", example = "padel")
            @PathVariable String sportCode,
            @Parameter(description = "Optional request correlation identifier.")
            @RequestHeader(value = "X-Correlation-ID", required = false)
            String correlationId,
            @RequestBody ResourceSportConfigurationDto.ConfigureRequest request,
            JwtAuthenticationToken authentication) {
        var actorUserId = actorResolver.resolveUserId(authentication);
        return ResourceSportConfigurationDto.Response.from(
                configurationService.configure(
                        new ResourceSportConfigurationService.ConfigureResourceSportCommand(
                                organizationId,
                                venueId,
                                resourceId,
                                sportCode,
                                actorUserId,
                                correlationId,
                                request.allowedDurationsMinutes(),
                                request.startIntervalMinutes(),
                                request.postBookingBufferMinutes(),
                                request.scheduleTemplateId())));
    }
}
