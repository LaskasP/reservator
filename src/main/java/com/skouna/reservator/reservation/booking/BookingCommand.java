package com.skouna.reservator.reservation.booking;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.UnprocessableEntityException;
import com.skouna.reservator.reservation.idempotency.IdempotencyService;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Schema(description = "Select an exact option returned by venue availability.")
public record BookingCommand(
        @Schema(description = "Bookable resource", example = "3e919b06-17cc-48ec-889b-c3da796d4b17") UUID resourceId,
        @Schema(description = "Global sport", example = "00000000-0000-0000-0000-000000000001") UUID sportId,
        @Schema(description = "Start including the venue offset", example = "2027-01-11T08:00:00+02:00")
        @JsonFormat(without = JsonFormat.Feature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE) OffsetDateTime startsAt,
        @Schema(description = "Customer-visible duration", example = "60") int durationMinutes) {

    void validate() {
        if (resourceId == null || sportId == null || startsAt == null || durationMinutes <= 0) {
            throw invalid(ErrorCode.VALIDATION_FAILED, "/", "Provide a resource, sport, start and positive duration.");
        }
    }

    String fingerprint() {
        return IdempotencyService.fingerprint(resourceId.toString(), sportId.toString(),
                startsAt.toString(), Integer.toString(durationMinutes));
    }

    static UnprocessableEntityException invalid(ErrorCode code, String field, String detail) {
        return new UnprocessableEntityException(code, detail, List.of(
                new UnprocessableEntityException.FieldProblem(field, code.name(), detail)));
    }
}
