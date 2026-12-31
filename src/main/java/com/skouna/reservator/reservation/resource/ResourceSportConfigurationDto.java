package com.skouna.reservator.reservation.resource;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;
import java.util.UUID;

final class ResourceSportConfigurationDto {

    private ResourceSportConfigurationDto() {
    }

    @Schema(
            name = "ConfigureResourceSportRequest",
            description = "Booking rules for one existing global Sport on a resource.")
    record ConfigureRequest(
            @Schema(description = "Positive allowed customer-visible durations in minutes.", example = "[60,90]")
            List<Integer> allowedDurationsMinutes,
            @Schema(description = "Positive start grid interval in minutes.", example = "30")
            int startIntervalMinutes,
            @Schema(description = "Non-negative blocking buffer after the visible booking in minutes.", example = "15")
            int postBookingBufferMinutes,
            @Schema(description = "Organization schedule template for the recurring sport restriction. Omit or send null to clear it.",
                    example = "123e4567-e89b-12d3-a456-426614174000", nullable = true)
            UUID scheduleTemplateId) {
    }

    @Schema(
            name = "ResourceSportConfigurationResponse",
            description = "Active booking configuration for one resource and global Sport.")
    record Response(
            @Schema(description = "Opaque configuration identifier.")
            UUID id,
            @Schema(description = "Owning organization identifier.")
            UUID organizationId,
            @Schema(description = "Bookable resource identifier.")
            UUID resourceId,
            @Schema(description = "Stable global Sport code.", example = "padel")
            String sportCode,
            @Schema(description = "Allowed booking durations in ascending order.")
            List<Integer> allowedDurationsMinutes,
            @Schema(description = "Start grid interval in minutes.")
            int startIntervalMinutes,
            @Schema(description = "Post-booking blocking buffer in minutes.")
            int postBookingBufferMinutes,
            @Schema(description = "Whether this resource-sport configuration is enabled.")
            boolean active,
            @Schema(description = "Schedule template for the recurring sport restriction, if assigned.",
                    example = "123e4567-e89b-12d3-a456-426614174000", nullable = true)
            UUID scheduleTemplateId) {

        static Response from(
                ResourceSportConfigurationService.ResourceSportConfigurationResult result) {
            return new Response(
                    result.id(),
                    result.organizationId(),
                    result.resourceId(),
                    result.sportCode(),
                    result.allowedDurationsMinutes(),
                    result.startIntervalMinutes(),
                    result.postBookingBufferMinutes(),
                    result.active(),
                    result.scheduleTemplateId());
        }
    }
}
