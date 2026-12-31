package com.skouna.reservator.reservation.resource;

import com.skouna.reservator.catalog.resource.BookableResourceService;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

final class ResourceSetupDto {

    private ResourceSetupDto() {
    }

    @Schema(
            name = "CreateBookableResourceRequest",
            description = "Intrinsic details for a new inactive bookable resource.")
    record CreateResourceRequest(
            @Schema(description = "Resource display name.", example = "Panoramic Court 1")
            String name,
            @Schema(description = "Optional resource description.", example = "Covered padel court")
            String description) {
    }

    @Schema(
            name = "BookableResourceResponse",
            description = "Organization-scoped independently bookable physical resource.")
    record ResourceResponse(
            @Schema(description = "Opaque resource identifier.", example = "3e919b06-17cc-48ec-889b-c3da796d4b17")
            UUID id,
            @Schema(description = "Owning organization identifier.", example = "806bdd0c-561b-4fc5-b9c8-1ed04f2fb856")
            UUID organizationId,
            @Schema(description = "Owning venue identifier.", example = "d0715e72-36f4-4af4-8c17-bb86a8ca22b5")
            UUID venueId,
            @Schema(description = "Resource display name.", example = "Panoramic Court 1")
            String name,
            @Schema(description = "Optional resource description.", example = "Covered padel court")
            String description,
            @Schema(description = "Whether explicit activation has succeeded.", example = "false")
            boolean active,
            @Schema(description = "Whether availability calculation may currently use the resource.", example = "false")
            boolean eligibleForAvailability) {

        static ResourceResponse from(
                BookableResourceService.ResourceResult result,
                boolean eligibleForAvailability) {
            return new ResourceResponse(
                    result.id(),
                    result.organizationId(),
                    result.venueId(),
                    result.name(),
                    result.description(),
                    result.active(),
                    eligibleForAvailability);
        }
    }
}
