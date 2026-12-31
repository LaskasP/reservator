package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.config.security.AuthenticatedActorResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ProblemDetail;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@Tag(name = "Staff reservations", description = "Organization-scoped bookings and decisions.")
@SecurityRequirement(name = "bearerAuth")
class ReservationAttendanceController {

    private final AuthenticatedActorResolver actors;
    private final ReservationAttendanceService service;

    ReservationAttendanceController(AuthenticatedActorResolver actors, ReservationAttendanceService service) {
        this.actors = actors;
        this.service = service;
    }

    @PostMapping("/api/v1/organizations/{organizationId}/reservations/{id}/attendance")
    @Operation(summary = "Record or correct reservation attendance",
            description = "Records an attendance outcome at or after the end of a confirmed reservation. A correction requires a reason code.")
    @ApiResponse(responseCode = "200", description = "The reservation with its attendance outcome.",
            content = @Content(schema = @Schema(implementation = ReservationView.class)))
    @ApiResponse(responseCode = "400", description = "A request parameter, header, or body could not be read.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Authentication is required.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "The organization or reservation is absent or hidden.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "The reservation cannot be marked or the idempotency key was reused.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "The attendance fields are invalid.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    ReservationView record(
            @Parameter(description = "Owning organization identifier.", example = "123e4567-e89b-12d3-a456-426614174000")
            @PathVariable UUID organizationId,
            @Parameter(description = "Reservation identifier.", example = "123e4567-e89b-12d3-a456-426614174001")
            @PathVariable UUID id,
            @Parameter(description = "Key identifying one intended attendance command.",
                    example = "123e4567-e89b-12d3-a456-426614174002")
            @RequestHeader("Idempotency-Key") UUID key,
            @Parameter(description = "Optional request correlation identifier.", example = "attendance-20270111")
            @RequestHeader(value = "X-Correlation-ID", required = false) String correlationId,
            @RequestBody AttendanceRequest request,
            JwtAuthenticationToken authentication) {
        return service.record(new ReservationAttendanceService.RecordAttendanceCommand(
                organizationId, actors.resolveUserId(authentication), id, key, correlationId,
                request.attendance(), request.reasonCode(), request.note()));
    }

    @Schema(name = "RecordReservationAttendanceRequest", description = "Attendance outcome for a completed visit.")
    record AttendanceRequest(
            @Schema(description = "Observed visit outcome.", allowableValues = {"ATTENDED", "NO_SHOW"}, example = "ATTENDED")
            String attendance,
            @Schema(description = "Reason for correcting an existing outcome.",
                    allowableValues = {"RECORDED_IN_ERROR", "NEW_INFORMATION"}, example = "NEW_INFORMATION")
            String reasonCode,
            @Schema(description = "Optional privileged context, up to 1000 characters.",
                    maxLength = 1000, example = "Attendance was verified at the front desk.")
            String note) {
    }
}

