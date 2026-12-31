package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.config.security.AuthenticatedActorResolver;
import com.skouna.reservator.reservation.booking.OperationalBookingQueryService.BlockFilters;
import com.skouna.reservator.reservation.booking.OperationalBookingQueryService.PageQuery;
import com.skouna.reservator.reservation.booking.OperationalBookingQueryService.ReservationFilters;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}")
@Tag(name = "Booking operations", description = "Organization-scoped reservation and block views for staff and admins.")
@SecurityRequirement(name = "bearerAuth")
class OperationalBookingController {

    private final AuthenticatedActorResolver actors;
    private final OperationalBookingQueryService queries;

    OperationalBookingController(AuthenticatedActorResolver actors, OperationalBookingQueryService queries) {
        this.actors = actors;
        this.queries = queries;
    }

    @GetMapping("/reservations")
    @Operation(summary = "List organization reservations",
            description = "Filter operational reservations by inclusive startFrom, exclusive startTo, status, "
                    + "venue, resource, sport, customer reference, actor or attendance outcome. "
                    + "Page numbers start at zero. The maximum page size is 100. Sort by startsAt,asc or startsAt,desc.")
    OperationalPage<OperationalReservationView> reservations(
            @PathVariable UUID organizationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime startFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime startTo,
            @RequestParam(required = false) UUID venueId,
            @RequestParam(required = false) UUID resourceId,
            @RequestParam(required = false) UUID sportId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String attendance,
            @RequestParam(required = false) String reservedForId,
            @RequestParam(required = false) UUID createdByUserId,
            @Parameter(description = "Include only reservations with an end at or before the current time", example = "true")
            @RequestParam(defaultValue = "false") boolean past,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "startsAt,asc") String sort,
            JwtAuthenticationToken authentication) {
        var filters = new ReservationFilters(startFrom, startTo, venueId, resourceId, sportId,
                status, attendance, reservedForId, createdByUserId, past);
        return queries.reservations(organizationId, actors.resolveUserId(authentication), filters,
                new PageQuery(page, size, sort));
    }

    @GetMapping("/blocks")
    @Operation(summary = "List organization blocks",
            description = "Filter venue and resource blocks by start range, venue or affected resource. "
                    + "A resource filter includes blocks on its venue. Uses the same pagination and sort as reservations.")
    OperationalPage<OperationalBlockView> blocks(
            @PathVariable UUID organizationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime startFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime startTo,
            @RequestParam(required = false) UUID venueId,
            @RequestParam(required = false) UUID resourceId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "startsAt,asc") String sort,
            JwtAuthenticationToken authentication) {
        var filters = new BlockFilters(startFrom, startTo, venueId, resourceId);
        return queries.blocks(organizationId, actors.resolveUserId(authentication), filters,
                new PageQuery(page, size, sort));
    }

}
