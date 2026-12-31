package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.catalog.resource.BookableResourceService;
import com.skouna.reservator.catalog.sport.SportService;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.ResourceNotFoundException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
class OperationalBookingQueryService {

    private static final String OPERATIONAL_STATUS = """
            CASE WHEN status = 'HELD' AND hold_expires_at <= :queryTime THEN 'EXPIRED'
                 WHEN status = 'PENDING_APPROVAL' AND approval_deadline <= :queryTime THEN 'REJECTED'
                 ELSE status END
            """;
    private static final String RESERVATION_COLUMNS = """
            id, venue_id, resource_id, sport_id, reserved_for_type, reserved_for_id, created_by_user_id,
            starts_at, ends_at, zone_id, %s AS status, attendance, hold_expires_at, approval_deadline
            """.formatted(OPERATIONAL_STATUS);
    private static final String BLOCK_COLUMNS = """
            id, venue_id, resource_id, CASE WHEN resource_id IS NULL THEN 'VENUE' ELSE 'RESOURCE' END AS scope,
            starts_at, ends_at, reason
            """;
    private static final Set<String> STATUSES =
            Set.of("HELD", "CONFIRMED", "PENDING_APPROVAL", "CANCELLED", "EXPIRED", "REJECTED");
    private static final Set<String> ATTENDANCE_OUTCOMES = Set.of("UNRECORDED", "ATTENDED", "NO_SHOW");

    private final OrganizationService organizations;
    private final VenueService venues;
    private final BookableResourceService resources;
    private final SportService sports;
    private final JdbcClient jdbc;
    private final Clock clock;

    OperationalBookingQueryService(
            OrganizationService organizations, VenueService venues, BookableResourceService resources,
            SportService sports, JdbcClient jdbc, Clock clock) {
        this.organizations = organizations;
        this.venues = venues;
        this.resources = resources;
        this.sports = sports;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OperationalPage<OperationalReservationView> reservations(
            UUID organizationId, UUID actorId, ReservationFilters filters, PageQuery page) {
        organizations.requireStaff(organizationId, actorId);
        validatePage(page);
        var where = startRange(organizationId, filters.startFrom(), filters.startTo());
        validateReservationFilters(organizationId, filters);
        where.params.put("queryTime", clock.instant().atOffset(ZoneOffset.UTC));
        if (filters.past()) {
            where.sql.append(" AND ends_at <= :queryTime");
        }

        where.add("venue_id = :venueId", "venueId", filters.venueId());
        where.add("resource_id = :resourceId", "resourceId", filters.resourceId());
        where.add("sport_id = :sportId", "sportId", filters.sportId());
        where.add(OPERATIONAL_STATUS + " = :status", "status", filters.status());
        where.add("attendance = :attendance", "attendance", filters.attendance());
        where.add("reserved_for_id = :reservedForId", "reservedForId", filters.reservedForId());
        where.add("created_by_user_id = :createdByUserId", "createdByUserId", filters.createdByUserId());
        return readPage("reservation", RESERVATION_COLUMNS, where, page, OperationalReservationView.class);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public OperationalPage<OperationalBlockView> blocks(
            UUID organizationId, UUID actorId, BlockFilters filters, PageQuery page) {
        organizations.requireStaff(organizationId, actorId);
        validatePage(page);
        var where = startRange(organizationId, filters.startFrom(), filters.startTo());
        if (filters.venueId() != null) {
            venues.get(organizationId, filters.venueId());
            where.add("venue_id = :venueId", "venueId", filters.venueId());
        }
        if (filters.resourceId() != null) {
            var resource = resources.get(organizationId, filters.resourceId());
            where.add("(resource_id = :resourceId OR (resource_id IS NULL AND venue_id = :resourceVenueId))",
                    "resourceId", resource.id());
            where.params.put("resourceVenueId", resource.venueId());
        }
        return readPage("booking_block", BLOCK_COLUMNS, where, page, OperationalBlockView.class);
    }

    private Conditions startRange(UUID organizationId, OffsetDateTime from, OffsetDateTime to) {
        validateStartRange(from, to);
        var where = new Conditions(organizationId);
        where.add("starts_at >= :startFrom", "startFrom", from);
        where.add("starts_at < :startTo", "startTo", to);
        return where;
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
        if (filters.reservedForId() != null) {
            requireReservationReference(organizationId, "reserved_for_id", filters.reservedForId());
        }
        if (filters.createdByUserId() != null) {
            requireReservationReference(organizationId, "created_by_user_id", filters.createdByUserId());
        }
    }

    private void requireReservationReference(UUID organizationId, String column, Object value) {
        var exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM reservation WHERE organization_id = ? AND "
                        + column + " = ?)")
                .params(organizationId, value).query(Boolean.class).single();
        if (!exists) {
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

    private <T> OperationalPage<T> readPage(
            String table, String columns, Conditions where, PageQuery page, Class<T> type) {
        var fromWhere = " FROM " + table + " WHERE " + where.sql;
        var count = jdbc.sql("SELECT COUNT(*)" + fromWhere).params(where.params).query(Long.class).single();
        var direction = page.sort().equals("startsAt,desc") ? " DESC" : " ASC";
        var items = jdbc.sql("SELECT " + columns + fromWhere + " ORDER BY starts_at" + direction
                        + ", id ASC LIMIT :limit OFFSET :offset")
                .params(where.params)
                .param("limit", page.size())
                .param("offset", (long) page.page() * page.size())
                .query(type).list();
        return OperationalPage.of(items, page.page(), page.size(), count);
    }

    record ReservationFilters(
            OffsetDateTime startFrom, OffsetDateTime startTo, UUID venueId, UUID resourceId, UUID sportId,
            String status, String attendance, String reservedForId, UUID createdByUserId, boolean past) {
    }

    record BlockFilters(OffsetDateTime startFrom, OffsetDateTime startTo, UUID venueId, UUID resourceId) {
    }

    record PageQuery(int page, int size, String sort) {
    }

    private static class Conditions {

        private final StringBuilder sql = new StringBuilder("organization_id = :organizationId");
        private final Map<String, Object> params = new HashMap<>();

        private Conditions(UUID organizationId) {
            params.put("organizationId", organizationId);
        }

        private void add(String expression, String parameter, Object value) {
            if (value != null) {
                sql.append(" AND ").append(expression);
                params.put(parameter, value);
            }
        }
    }
}
