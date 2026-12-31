package com.skouna.reservator.reservation.staff;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.config.security.AuthenticatedActorResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/staff")
@Tag(name = "Staff membership", description = "Manage an organization's staff membership as its administrator.")
@SecurityRequirement(name = "bearerAuth")
class StaffMembershipController {

    private final AuthenticatedActorResolver actorResolver;
    private final StaffMembershipService membershipService;

    StaffMembershipController(AuthenticatedActorResolver actorResolver, StaffMembershipService membershipService) {
        this.actorResolver = actorResolver;
        this.membershipService = membershipService;
    }

    @PutMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Add staff membership",
            description = "Adds an already registered user to the organization as STAFF. Repeating an existing assignment returns 204.")
    @ApiResponse(responseCode = "204", description = "Staff membership exists.")
    @ApiResponse(responseCode = "404", description = "Organization or eligible user is absent or hidden by tenant isolation.")
    void add(
            @Parameter(description = "Organization identifier.", example = "806bdd0c-561b-4fc5-b9c8-1ed04f2fb856")
            @PathVariable UUID organizationId,
            @Parameter(description = "Registered user's internal identifier.", example = "d0715e72-36f4-4af4-8c17-bb86a8ca22b5")
            @PathVariable UUID userId,
            @Parameter(description = "Request correlation identifier.", example = "01JXYZABCDEF")
            @RequestHeader(value = "X-Correlation-ID", required = false) String correlationId,
            JwtAuthenticationToken authentication) {
        membershipService.add(new OrganizationService.StaffMembershipCommand(
                organizationId, actorResolver.resolveUserId(authentication), userId), correlationId);
    }

    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove staff membership",
            description = "Removes STAFF membership from a registered user. Repeating a removal returns 204.")
    @ApiResponse(responseCode = "204", description = "Staff membership is absent.")
    @ApiResponse(responseCode = "404", description = "Organization or eligible user is absent or hidden by tenant isolation.")
    void remove(
            @Parameter(description = "Organization identifier.", example = "806bdd0c-561b-4fc5-b9c8-1ed04f2fb856")
            @PathVariable UUID organizationId,
            @Parameter(description = "Registered user's internal identifier.", example = "d0715e72-36f4-4af4-8c17-bb86a8ca22b5")
            @PathVariable UUID userId,
            @Parameter(description = "Request correlation identifier.", example = "01JXYZABCDEF")
            @RequestHeader(value = "X-Correlation-ID", required = false) String correlationId,
            JwtAuthenticationToken authentication) {
        membershipService.remove(new OrganizationService.StaffMembershipCommand(
                organizationId, actorResolver.resolveUserId(authentication), userId), correlationId);
    }
}
