package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.catalog.sport.SportService;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

@Service
class OperationalBookingQueryService {

    private static final Set<String> STATUSES =
            Set.of("HELD", "CONFIRMED", "PENDING_APPROVAL", "CANCELLED", "EXPIRED", "REJECTED");
    private static final Set<String> ATTENDANCE_OUTCOMES = Set.of("UNRECORDED", "ATTENDED", "NO_SHOW");

    private final OrganizationService organizations;
    private final VenueService venues;
    private final BookableResourceService resources;
    private final SportService sports;
    private final OperationalBookingReadRepository bookingReads;
    private final Clock clock;

    OperationalBookingQueryService(
            OrganizationService organizations, VenueService venues, BookableResourceService resources,
            SportService sports, OperationalBookingReadRepository bookingReads, Clock clock) {
        this.organizations = organizations;
        this.venues = venues;
        this.resources = resources;
        this.sports = sports;
        this.bookingReads = bookingReads;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OperationalPage<OperationalReservationView> reservations(
            UUID organizationId, UUID actorId, ReservationFilters filters, PageQuery page) {
        organizations.requireStaff(organizationId, actorId);
        validatePage(page);
        validateStartRange(filters.startFrom(), filters.startTo());
        validateReservationFilters(organizationId, filters);
        var queryTime = clock.instant().atOffset(ZoneOffset.UTC);
        return bookingReads.reservations(organizationId, filters, page, queryTime);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OperationalPage<OperationalBlockView> blocks(
            UUID organizationId, UUID actorId, BlockFilters filters, PageQuery page) {
        organizations.requireStaff(organizationId, actorId);
        validatePage(page);
        validateStartRange(filters.startFrom(), filters.startTo());
        if (filters.venueId() != null) {
            venues.get(organizationId, filters.venueId());
        }
        var resourceVenueId = filters.resourceId() == null
                ? null : resources.get(organizationId, filters.resourceId()).venueId();
        return bookingReads.blocks(organizationId, filters, resourceVenueId, page);
    }

    private void validateReservationFilters(UUID organizationId, ReservationFilters filters) {
        if (filters.status() != null && !STATUSES.contains(filters.status())) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/status", "Invalid reservation status.");
        }
        if (filters.attendance() != null && !ATTENDANCE_OUTCOMES.contains(filters.attendance())) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/attendance", "Invalid attendance outcome.");
        }
        if (filters.venueId() != null) {
            venues.get(organizationId, filters.venueId());
        }
        if (filters.resourceId() != null) {
            resources.get(organizationId, filters.resourceId());
        }
        if (filters.sportId() != null) {
            sports.requireExisting(filters.sportId());
        }
        if ((filters.reservedForId() != null && !bookingReads.hasReservedFor(organizationId, filters.reservedForId()))
                || (filters.createdByUserId() != null && !bookingReads.hasCreatedBy(organizationId, filters.createdByUserId()))) {
            throw new ResourceNotFoundException(ErrorCode.RESOURCE_NOT_FOUND, "Reservation filter not found.");
        }
    }

    private void validateStartRange(OffsetDateTime from, OffsetDateTime to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/startTo", "End of range must follow its start.");
        }
    }

    private void validatePage(PageQuery page) {
        if (page.page() < 0) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/page", "Page must be zero or greater.");
        }
        if (page.size() < 1 || page.size() > 100) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/size", "Page size must be from 1 to 100.");
        }
        if (!page.sort().equals("startsAt,asc") && !page.sort().equals("startsAt,desc")) {
            throw BookingCommand.invalid(ErrorCode.VALIDATION_FAILED, "/sort", "Sort must be startsAt,asc or startsAt,desc.");
        }
    }

    record ReservationFilters(
            OffsetDateTime startFrom, OffsetDateTime startTo, UUID venueId, UUID resourceId, UUID sportId,
            String status, String attendance, String reservedForId, UUID createdByUserId, boolean past) {
    }

    record BlockFilters(OffsetDateTime startFrom, OffsetDateTime startTo, UUID venueId, UUID resourceId) {
    }

    record PageQuery(int page, int size, String sort) {
    }
}
