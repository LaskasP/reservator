package com.skouna.reservator.reservation.schedule;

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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/schedule-templates")
@Tag(
        name = "Schedule templates",
        description = "Manage reusable organization-scoped venue-local weekly schedules.")
class ScheduleTemplateController {

    private final AuthenticatedActorResolver actorResolver;
    private final ScheduleTemplateService templateService;

    ScheduleTemplateController(
            AuthenticatedActorResolver actorResolver,
            ScheduleTemplateService templateService) {
        this.actorResolver = actorResolver;
        this.templateService = templateService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            summary = "Create a weekly schedule template",
            description = "Creates a named reusable template with one or more non-overlapping venue-local windows.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
            @ApiResponse(
                    responseCode = "201",
                    description = "Schedule template created, or its original idempotent result returned.",
                    content = @Content(schema = @Schema(
                            implementation = ScheduleTemplateDto.Response.class))),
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
                    description = "Organization is absent or hidden by tenant isolation.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "409",
                    description = "Idempotency key was reused with a different payload.",
                    content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(
                    responseCode = "422",
                    description = "Template or window values are invalid or overlap.",
                    content = @Content(
                            schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(value = """
                                    {"status":422,"code":"VALIDATION_FAILED","errors":[{"pointer":"/windows","code":"OVERLAPPING_WINDOWS","detail":"Weekly windows must not overlap."}]}
                                    """)))
    })
    ScheduleTemplateDto.Response create(
            @Parameter(description = "Owning organization identifier.")
            @PathVariable UUID organizationId,
            @Parameter(description = "Client-generated command identifier.")
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Parameter(description = "Optional request correlation identifier.")
            @RequestHeader(value = "X-Correlation-ID", required = false)
            String correlationId,
            @RequestBody ScheduleTemplateDto.CreateRequest request,
            JwtAuthenticationToken authentication) {
        var actorUserId = actorResolver.resolveUserId(authentication);
        var windows = request.windows() == null
                ? null
                : request.windows().stream()
                        .map(window -> new ScheduleTemplateService.WeeklyWindowCommand(
                                window.dayOfWeek(),
                                window.startTime(),
                                window.endTime(),
                                window.endDayOffset()))
                        .toList();
        return ScheduleTemplateDto.Response.from(templateService.create(
                new ScheduleTemplateService.CreateScheduleTemplateCommand(
                        organizationId,
                        actorUserId,
                        idempotencyKey,
                        correlationId,
                        request.name(),
                        windows)));
    }
}
