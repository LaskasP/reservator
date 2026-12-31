package com.skouna.reservator.reservation.policy;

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
@RequestMapping("/api/v1/organizations/{organizationId}/booking-policy")
@Tag(
        name = "Booking policy",
        description = "Configure organization-wide hold, booking, confirmation, cancellation, and approval rules.")
class BookingPolicyController {

    private final AuthenticatedActorResolver actorResolver;
    private final BookingPolicyService policyService;

    BookingPolicyController(
            AuthenticatedActorResolver actorResolver,
            BookingPolicyService policyService) {
        this.actorResolver = actorResolver;
        this.policyService = policyService;
    }

    @PutMapping
    @Operation(
            summary = "Configure organization booking policy",
            description = "Creates or replaces the naturally idempotent organization-wide booking policy and writes audit evidence.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "200",
                    description = "Booking policy configured.",
                    content = @Content(schema = @Schema(
                            implementation = BookingPolicyDto.Response.class))),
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
                    description = "Organization is absent or hidden by tenant isolation.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "422",
                    description = "One or more policy values are invalid.",
                    content = @Content(
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(value = """
                                    {"status":422,"code":"VALIDATION_FAILED","errors":[{"pointer":"/holdTtlMinutes","code":"MUST_BE_POSITIVE","detail":"Value must be positive."}]}
                                    """)))
    })
    BookingPolicyDto.Response configure(
            @Parameter(description = "Owning organization identifier.")
            @PathVariable UUID organizationId,
            @Parameter(description = "Optional request correlation identifier.")
            @RequestHeader(value = "X-Correlation-ID", required = false)
            String correlationId,
            @RequestBody BookingPolicyDto.ConfigureRequest request,
            JwtAuthenticationToken authentication) {
        var actorUserId = actorResolver.resolveUserId(authentication);
        return BookingPolicyDto.Response.from(policyService.configure(
                new BookingPolicyService.ConfigureBookingPolicyCommand(
                        organizationId,
                        actorUserId,
                        correlationId,
                        request.holdTtlMinutes(),
                        request.minimumNoticeMinutes(),
                        request.maximumAdvanceDays(),
                        request.confirmationMode(),
                        request.cancellationCutoffMinutes(),
                        request.approvalTimeoutMinutes())));
    }
}
