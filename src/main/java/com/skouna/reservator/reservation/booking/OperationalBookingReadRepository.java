package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.reservation.booking.OperationalBookingQueryService.BlockFilters;
import com.skouna.reservator.reservation.booking.OperationalBookingQueryService.PageQuery;
import com.skouna.reservator.reservation.booking.OperationalBookingQueryService.ReservationFilters;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Repository
class OperationalBookingReadRepository {

    // Compute deadline outcomes in SQL so status filtering, total counts, and page results
    // use the same projection without loading reservations outside the requested page.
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

    private final JdbcClient jdbc;

    OperationalBookingReadRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    OperationalPage<OperationalReservationView> reservations(
            UUID organizationId, ReservationFilters filters, PageQuery page, OffsetDateTime queryTime) {
        var where = startRange(organizationId, filters.startFrom(), filters.startTo());
        where.params.put("queryTime", queryTime);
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

    OperationalPage<OperationalBlockView> blocks(
            UUID organizationId, BlockFilters filters, UUID resourceVenueId, PageQuery page) {
        var where = startRange(organizationId, filters.startFrom(), filters.startTo());
        where.add("venue_id = :venueId", "venueId", filters.venueId());
        if (filters.resourceId() != null) {
            where.add("(resource_id = :resourceId OR (resource_id IS NULL AND venue_id = :resourceVenueId))",
                    "resourceId", filters.resourceId());
            where.params.put("resourceVenueId", resourceVenueId);
        }
        return readPage("booking_block", BLOCK_COLUMNS, where, page, OperationalBlockView.class);
    }

    boolean hasReservedFor(UUID organizationId, String reservedForId) {
        return hasReservationReference(organizationId, "reserved_for_id", reservedForId);
    }

    boolean hasCreatedBy(UUID organizationId, UUID createdByUserId) {
        return hasReservationReference(organizationId, "created_by_user_id", createdByUserId);
    }

    private boolean hasReservationReference(UUID organizationId, String column, Object value) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM reservation WHERE organization_id = ? AND "
                        + column + " = ?)")
                .params(organizationId, value).query(Boolean.class).single();
    }

    private static Conditions startRange(UUID organizationId, OffsetDateTime from, OffsetDateTime to) {
        var where = new Conditions(organizationId);
        where.add("starts_at >= :startFrom", "startFrom", from);
        where.add("starts_at < :startTo", "startTo", to);
        return where;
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
