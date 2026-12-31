package com.skouna.reservator.reservation.venue;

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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/venues")
@Tag(name = "Venues", description = "Manage organization-scoped physical venues.")
class VenueController {

    private final AuthenticatedActorResolver actorResolver;
    private final VenueCommandService venueCommandService;

    VenueController(
            AuthenticatedActorResolver actorResolver,
            VenueCommandService venueCommandService) {
        this.actorResolver = actorResolver;
        this.venueCommandService = venueCommandService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            summary = "Create a venue",
            description = "Creates a venue for the authenticated organization admin. Retries require the same Idempotency-Key and payload.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "201",
                    description = "Venue created, or the original idempotent result returned.",
                    content = @Content(schema = @Schema(implementation = VenueDto.Response.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = "Malformed JSON, identifier, or missing Idempotency-Key.",
                    content = @Content(
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(value = """
                                    {"status":400,"code":"MALFORMED_REQUEST","traceId":"01JXYZABCDEF"}
                                    """))),
            @ApiResponse(
                    responseCode = "401",
                    description = "Missing or invalid bearer token.",
                    content = @Content(
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(value = """
                                    {"status":401,"code":"UNAUTHENTICATED","traceId":"01JXYZABCDEF"}
                                    """))),
            @ApiResponse(
                    responseCode = "404",
                    description = "Organization is absent or hidden by tenant isolation.",
                    content = @Content(
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(value = """
                                    {"status":404,"code":"RESOURCE_NOT_FOUND","traceId":"01JXYZABCDEF"}
                                    """))),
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
                    description = "Venue fields violate semantic validation.",
                    content = @Content(
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(value = """
                                    {"status":422,"code":"VALIDATION_FAILED","traceId":"01JXYZABCDEF","errors":[{"pointer":"/timeZone","code":"INVALID_TIME_ZONE","detail":"Time zone must be a recognized IANA identifier."}]}
                                    """)))
    })
    VenueDto.Response create(
            @Parameter(description = "Owning organization identifier.", example = "806bdd0c-561b-4fc5-b9c8-1ed04f2fb856")
            @PathVariable UUID organizationId,
            @Parameter(description = "Client-generated command identifier.", example = "352a3c8e-6c8f-4a4f-8242-b286542d407c")
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Parameter(description = "Request correlation identifier.", example = "01JXYZABCDEF")
            @RequestHeader(value = "X-Correlation-ID", required = false) String correlationId,
            @RequestBody VenueDto.CreateRequest request,
            JwtAuthenticationToken authentication) {
        var actorUserId = actorResolver.resolveUserId(authentication);
        var result = venueCommandService.create(new VenueCommandService.CreateVenueCommand(
                organizationId,
                actorUserId,
                idempotencyKey,
                correlationId,
                request.name(),
                toAddress(request.address()),
                request.latitude(),
                request.longitude(),
                request.timeZone(),
                request.active()));
        return VenueDto.Response.from(result);
    }

    @GetMapping("/{venueId}")
    @Operation(
            summary = "Get a venue",
            description = "Returns an organization-scoped venue to an authenticated organization administrator.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Organization-scoped venue returned.",
                    content = @Content(schema = @Schema(implementation = VenueDto.Response.class))),
            @ApiResponse(
                    responseCode = "400",
                    description = "Malformed organization or venue identifier.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "401",
                    description = "Missing or invalid bearer token.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "404",
                    description = "Venue is absent or hidden by tenant isolation.",
                    content = @Content(
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(value = """
                                    {"status":404,"code":"RESOURCE_NOT_FOUND","traceId":"01JXYZABCDEF"}
                                    """)))
    })
    VenueDto.Response get(
            @Parameter(description = "Owning organization identifier.", example = "806bdd0c-561b-4fc5-b9c8-1ed04f2fb856")
            @PathVariable UUID organizationId,
            @Parameter(description = "Venue identifier.", example = "d0715e72-36f4-4af4-8c17-bb86a8ca22b5")
            @PathVariable UUID venueId,
            JwtAuthenticationToken authentication) {
        var actorUserId = actorResolver.resolveUserId(authentication);
        return VenueDto.Response.from(venueCommandService.get(
                new VenueCommandService.GetVenueQuery(
                        organizationId,
                        venueId,
                        actorUserId)));
    }

    @PutMapping("/{venueId}/active")
    @Operation(summary = "Set venue activity",
            description = "Activates or deactivates the venue for new reservations. Existing reservations are preserved.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponse(responseCode = "200", description = "Venue in its requested lifecycle state.",
            content = @Content(schema = @Schema(implementation = VenueDto.Response.class)))
    @ApiResponse(responseCode = "404", description = "Venue is absent or hidden by tenant isolation.")
    @ApiResponse(responseCode = "422", description = "The active field is required.")
    VenueDto.Response setActive(
            @Parameter(description = "Owning organization identifier.", example = "806bdd0c-561b-4fc5-b9c8-1ed04f2fb856")
            @PathVariable UUID organizationId,
            @Parameter(description = "Venue identifier.", example = "d0715e72-36f4-4af4-8c17-bb86a8ca22b5")
            @PathVariable UUID venueId,
            @Parameter(description = "Request correlation identifier.", example = "01JXYZABCDEF")
            @RequestHeader(value = "X-Correlation-ID", required = false) String correlationId,
            @RequestBody VenueDto.SetActiveRequest request,
            JwtAuthenticationToken authentication) {
        return VenueDto.Response.from(venueCommandService.setActive(new VenueCommandService.SetActiveCommand(
                organizationId, venueId, actorResolver.resolveUserId(authentication), correlationId, request.active())));
    }

    @PostMapping("/{venueId}/time-zone-corrections")
    @Operation(summary = "Correct a venue time zone",
            description = "Changes the time zone of an inactive venue after checking for future reservations and blocks. Retries return the original result.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponse(responseCode = "200", description = "Venue with its corrected time zone.",
            content = @Content(schema = @Schema(implementation = VenueDto.Response.class)))
    @ApiResponse(responseCode = "404", description = "Venue is absent or hidden by tenant isolation.")
    @ApiResponse(responseCode = "409",
            description = "The venue is active, has future activity, or the idempotency key was reused.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class),
                    examples = @ExampleObject(value = """
                            {"status":409,"code":"VENUE_TIME_ZONE_CHANGE_BLOCKED","traceId":"01JXYZABCDEF"}
                            """)))
    @ApiResponse(responseCode = "422", description = "The time zone must be a recognized IANA identifier.")
    VenueDto.Response correctTimeZone(
            @Parameter(description = "Owning organization identifier.", example = "806bdd0c-561b-4fc5-b9c8-1ed04f2fb856")
            @PathVariable UUID organizationId,
            @Parameter(description = "Venue identifier.", example = "d0715e72-36f4-4af4-8c17-bb86a8ca22b5")
            @PathVariable UUID venueId,
            @Parameter(description = "Client-generated command identifier.", example = "352a3c8e-6c8f-4a4f-8242-b286542d407c")
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Parameter(description = "Request correlation identifier.", example = "01JXYZABCDEF")
            @RequestHeader(value = "X-Correlation-ID", required = false) String correlationId,
            @RequestBody VenueDto.CorrectTimeZoneRequest request,
            JwtAuthenticationToken authentication) {
        return VenueDto.Response.from(venueCommandService.correctTimeZone(new VenueCommandService.CorrectTimeZoneCommand(
                organizationId, venueId, actorResolver.resolveUserId(authentication),
                idempotencyKey, correlationId, request.timeZone())));
    }

    private VenueCommandService.Address toAddress(VenueDto.Address address) {
        return address == null
                ? null
                : new VenueCommandService.Address(
                        address.line1(),
                        address.line2(),
                        address.city(),
                        address.region(),
                        address.postalCode(),
                        address.countryCode());
    }
}
