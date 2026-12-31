package com.skouna.reservator.reservation.schedule;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

final class ResourceScheduleDto {

    private ResourceScheduleDto() {
    }

    @Schema(
            name = "AssignResourceScheduleRequest",
            description = "Selects the reusable weekly template that supplies a resource's recurring windows.")
    record AssignRequest(
            @Schema(description = "Organization-scoped schedule template identifier.")
            UUID scheduleTemplateId) {
    }

    @Schema(
            name = "ResourceScheduleResponse",
            description = "Current recurring schedule assignment for a resource.")
    record Response(
            @Schema(description = "Owning organization identifier.")
            UUID organizationId,
            @Schema(description = "Bookable resource identifier.")
            UUID resourceId,
            @Schema(description = "Assigned schedule template identifier.")
            UUID scheduleTemplateId) {

        static Response from(ResourceScheduleService.ResourceScheduleResult result) {
            return new Response(
                    result.organizationId(),
                    result.resourceId(),
                    result.scheduleTemplateId());
        }
    }
}
