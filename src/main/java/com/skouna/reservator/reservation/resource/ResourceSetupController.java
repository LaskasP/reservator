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
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping(
        "/api/v1/organizations/{organizationId}/venues/{venueId}/resources")
@Tag(
        name = "Bookable resources",
        description = "Configure organization-scoped independently bookable physical resources.")
class ResourceSetupController {

    private final AuthenticatedActorResolver actorResolver;
    private final ResourceSetupService setupService;

    ResourceSetupController(
            AuthenticatedActorResolver actorResolver,
            ResourceSetupService setupService) {
        this.actorResolver = actorResolver;
        this.setupService = setupService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            summary = "Create an inactive bookable resource",
            description = "Creates one physical resource under a venue. Activation is a separate command after booking configuration is complete.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "201",
                    description = "Inactive bookable resource created, or its original idempotent result returned.",
                    content = @Content(schema = @Schema(
                            implementation = ResourceSetupDto.ResourceResponse.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = "Malformed request or missing Idempotency-Key.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "401",
                    description = "Missing or invalid bearer token.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = "Organization or venue is absent or hidden by tenant isolation.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "409",
                    description = "Idempotency key was reused with a different payload.",
                    content = @Content(
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(value = """
                                    {"status":409,"code":"IDEMPOTENCY_KEY_REUSED","traceId":"01JXYZABCDEF"}
                                    """))),
            @ApiResponse(
                    responseCode = "422",
                    description = "Resource fields violate semantic validation.",
                    content = @Content(
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(value = """
                                    {"status":422,"code":"VALIDATION_FAILED","errors":[{"pointer":"/name","code":"REQUIRED","detail":"Resource name is required."}]}
                                    """)))
    })
    ResourceSetupDto.ResourceResponse createResource(
            @Parameter(description = "Owning organization identifier.")
            @PathVariable UUID organizationId,
            @Parameter(description = "Owning venue identifier.")
            @PathVariable UUID venueId,
            @Parameter(description = "Client-generated command identifier.")
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Parameter(description = "Optional request correlation identifier.")
            @RequestHeader(value = "X-Correlation-ID", required = false)
            String correlationId,
            @RequestBody ResourceSetupDto.CreateResourceRequest request,
            JwtAuthenticationToken authentication) {
        var actorUserId = actorResolver.resolveUserId(authentication);
        var result = setupService.createResource(
                new ResourceSetupService.CreateResourceCommand(
                        organizationId,
                        venueId,
                        actorUserId,
                        idempotencyKey,
                        correlationId,
                        request.name(),
                        request.description()));
        return ResourceSetupDto.ResourceResponse.from(result, false);
    }

    @PostMapping("/{resourceId}/activate")
    @Operation(
            summary = "Activate a completely configured bookable resource",
            description = "Validates organization booking policy, recurring resource schedule, and at least one active resource-sport configuration before activation.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Resource activated, or its original idempotent result returned.",
                    content = @Content(schema = @Schema(
                            implementation = ResourceSetupDto.ResourceResponse.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = "Malformed identifier or missing Idempotency-Key.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "401",
                    description = "Missing or invalid bearer token.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = "Organization, venue, or resource is absent or hidden by tenant isolation.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "409",
                    description = "Idempotency key was reused for another activation command.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "422",
                    description = "Required booking configuration is incomplete.",
                    content = @Content(
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(value = """
                                    {"status":422,"code":"RESOURCE_CONFIGURATION_INCOMPLETE","errors":[{"pointer":"/bookingPolicy","code":"REQUIRED","detail":"Organization booking policy must be configured."}]}
                                    """)))
    })
    ResourceSetupDto.ResourceResponse activateResource(
            @Parameter(description = "Owning organization identifier.")
            @PathVariable UUID organizationId,
            @Parameter(description = "Owning venue identifier.")
            @PathVariable UUID venueId,
            @Parameter(description = "Bookable resource identifier.")
            @PathVariable UUID resourceId,
            @Parameter(description = "Client-generated command identifier.")
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Parameter(description = "Optional request correlation identifier.")
            @RequestHeader(value = "X-Correlation-ID", required = false)
            String correlationId,
            JwtAuthenticationToken authentication) {
        var actorUserId = actorResolver.resolveUserId(authentication);
        var result = setupService.activateResource(
                new ResourceSetupService.ActivateResourceCommand(
                        organizationId,
                        venueId,
                        resourceId,
                        actorUserId,
                        idempotencyKey,
                        correlationId));
        return ResourceSetupDto.ResourceResponse.from(
                result.resource(),
                result.eligibleForAvailability());
    }

    @PutMapping("/{resourceId}/deactivation")
    @Operation(summary = "Deactivate a bookable resource",
            description = "Removes the resource from availability while retaining its existing reservations and configuration.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponse(responseCode = "200", description = "The resource is inactive.",
            content = @Content(schema = @Schema(implementation = ResourceSetupDto.ResourceResponse.class)))
    @ApiResponse(responseCode = "404", description = "Resource is absent or hidden by tenant isolation.")
    ResourceSetupDto.ResourceResponse deactivateResource(
            @Parameter(description = "Owning organization identifier.", example = "806bdd0c-561b-4fc5-b9c8-1ed04f2fb856")
            @PathVariable UUID organizationId,
            @Parameter(description = "Owning venue identifier.", example = "d0715e72-36f4-4af4-8c17-bb86a8ca22b5")
            @PathVariable UUID venueId,
            @Parameter(description = "Bookable resource identifier.", example = "50b836dd-7c5a-45d3-8320-ed75ea391399")
            @PathVariable UUID resourceId,
            @Parameter(description = "Request correlation identifier.", example = "01JXYZABCDEF")
            @RequestHeader(value = "X-Correlation-ID", required = false) String correlationId,
            JwtAuthenticationToken authentication) {
        var result = setupService.deactivateResource(new ResourceSetupService.DeactivateResourceCommand(
                organizationId, venueId, resourceId, actorResolver.resolveUserId(authentication), correlationId));
        return ResourceSetupDto.ResourceResponse.from(result, false);
    }
}
