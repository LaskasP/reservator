package com.skouna.reservator.reservation.schedule;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

final class ScheduleTemplateDto {

    private ScheduleTemplateDto() {
    }

    @Schema(
            name = "CreateScheduleTemplateRequest",
            description = "A reusable organization-scoped weekly schedule template.")
    record CreateRequest(
            @Schema(description = "Template display name.", example = "Standard Week")
            String name,
            @Schema(description = "Non-overlapping venue-local weekly windows.")
            List<WeeklyWindow> windows) {
    }

    @Schema(
            name = "WeeklyScheduleWindow",
            description = "One half-open venue-local weekly availability window.")
    record WeeklyWindow(
            @Schema(description = "ISO day of week.", example = "MONDAY")
            DayOfWeek dayOfWeek,
            @Schema(description = "Venue-local start time.", example = "08:00:00")
            LocalTime startTime,
            @Schema(description = "Venue-local end time.", example = "22:00:00")
            LocalTime endTime,
            @Schema(description = "0 for same-day end or 1 for next-day end.", example = "0")
            int endDayOffset) {
    }

    @Schema(
            name = "ScheduleTemplateResponse",
            description = "Persisted weekly schedule template and its windows.")
    record Response(
            @Schema(description = "Opaque schedule template identifier.")
            UUID id,
            @Schema(description = "Owning organization identifier.")
            UUID organizationId,
            @Schema(description = "Template display name.")
            String name,
            @Schema(description = "Venue-local weekly windows.")
            List<WeeklyWindow> windows) {

        static Response from(
                ScheduleTemplateService.ScheduleTemplateResult result) {
            return new Response(
                    result.id(),
                    result.organizationId(),
                    result.name(),
                    result.windows().stream()
                            .map(window -> new WeeklyWindow(
                                    window.dayOfWeek(),
                                    window.startTime(),
                                    window.endTime(),
                                    window.endDayOffset()))
                            .toList());
        }
    }
}
