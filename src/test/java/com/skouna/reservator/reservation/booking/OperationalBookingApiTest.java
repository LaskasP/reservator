package com.skouna.reservator.reservation.booking;

import com.jayway.jsonpath.JsonPath;
import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.reservation.BookingFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

import static com.skouna.reservator.reservation.BookingFixture.as;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(BookingFixture.class)
class OperationalBookingApiTest {

    private static final String RESERVATIONS = "/api/v1/organizations/{organizationId}/reservations";
    private static final String BLOCKS = "/api/v1/organizations/{organizationId}/blocks";
    private static final String PADEL = "00000000-0000-0000-0000-000000000001";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private BookingFixture fixture;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private OrganizationService organizations;

    @Test
    @DisplayName("GIVEN bookings in two organizations WHEN an admin lists reservations THEN the page shows only their organization")
    void listsOnlyTheAuthorizedOrganizationsReservations() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var customer = "customer-" + UUID.randomUUID();
        var id = placeHold(resource, customer, "2027-01-11T08:00:00+02:00");
        placeHold(fixture.resource(fixture.club()), customer, "2027-01-11T08:00:00+02:00");

        mvc.perform(get(RESERVATIONS, club.organizationId()).with(as(club.subject())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].status").value("HELD"))
                .andExpect(jsonPath("$.items[0].createdByUserId").value(fixture.user(customer).toString()))
                .andExpect(jsonPath("$.items[0].blockingEnd").doesNotExist())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    @DisplayName("GIVEN matching and nonmatching reservations WHEN staff filters and pages THEN pagination counts only matching results")
    void filtersBeforeSortingAndPaging() throws Exception {
        var club = fixture.club();
        var staff = "staff-" + UUID.randomUUID();
        organizations.addStaff(new OrganizationService.StaffMembershipCommand(
                club.organizationId(), club.adminId(), fixture.user(staff)));
        var resource = fixture.resource(club);
        var customer = "customer-" + UUID.randomUUID();
        var firstId = placeHold(resource, customer, "2027-01-11T08:00:00+02:00");
        placeHold(resource, "customer-" + UUID.randomUUID(), "2027-01-18T08:00:00+02:00");
        placeHold(resource, "customer-" + UUID.randomUUID(), "2027-01-25T08:00:00+02:00");
        placeHold(fixture.resource(club), "customer-" + UUID.randomUUID(), "2027-01-18T08:00:00+02:00");

        mvc.perform(get(RESERVATIONS, club.organizationId()).with(as(staff))
                        .param("startFrom", "2027-01-11T06:00:00Z").param("startTo", "2027-01-25T06:00:00Z")
                        .param("resourceId", resource.toString()).param("venueId", club.venueId().toString())
                        .param("sportId", PADEL).param("status", "HELD").param("attendance", "UNRECORDED")
                        .param("sort", "startsAt,desc").param("page", "1").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(firstId))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.totalElements").value(2));

        var userId = fixture.user(customer).toString();
        mvc.perform(get(RESERVATIONS, club.organizationId()).with(as(staff))
                        .param("reservedForId", userId).param("createdByUserId", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(firstId));
    }

    @Test
    @DisplayName("GIVEN venue and resource blocks WHEN an admin filters for a resource THEN both applicable scopes are listed")
    void listsResourceBlocksAndVenueBlocksAffectingIt() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var venueBlock = insertBlock(club, null, "2027-01-11T05:00:00Z");
        var resourceBlock = insertBlock(club, resource, "2027-01-11T06:00:00Z");
        insertBlock(club, fixture.resource(club), "2027-01-11T05:30:00Z");
        var anotherClub = fixture.club();
        insertBlock(anotherClub, null, "2027-01-11T04:30:00Z");

        mvc.perform(get(BLOCKS, club.organizationId()).with(as(club.subject()))
                        .param("resourceId", resource.toString()).param("sort", "startsAt,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(venueBlock.toString()))
                .andExpect(jsonPath("$.items[0].scope").value("VENUE"))
                .andExpect(jsonPath("$.items[1].id").value(resourceBlock.toString()))
                .andExpect(jsonPath("$.items[1].scope").value("RESOURCE"))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    @DisplayName("GIVEN an operator and a foreign resource filter WHEN viewing reservations THEN it is hidden like an unknown resource")
    void hidesForeignFiltersAndOtherOrganizations() throws Exception {
        var club = fixture.club();
        var other = fixture.club();
        var foreignResource = fixture.resource(other);

        mvc.perform(get(RESERVATIONS, other.organizationId()).with(as(club.subject())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        for (var resourceId : new UUID[]{foreignResource, UUID.randomUUID()}) {
            mvc.perform(get(RESERVATIONS, club.organizationId()).with(as(club.subject()))
                            .param("resourceId", resourceId.toString()))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }

        mvc.perform(get(RESERVATIONS, club.organizationId()).with(as(club.subject())).param("size", "101"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].pointer").value("/size"));
    }

    private UUID insertBlock(BookingFixture.Club club, UUID resource, String startsAt) {
        var id = UUID.randomUUID();
        var start = OffsetDateTime.parse(startsAt);
        jdbc.sql("""
                INSERT INTO booking_block (id, organization_id, venue_id, resource_id, starts_at, ends_at, reason)
                VALUES (:id, :organizationId, :venueId, :resourceId, :startsAt, :endsAt, 'Maintenance')
                """).param("id", id).param("organizationId", club.organizationId()).param("venueId", club.venueId())
                .param("resourceId", resource, java.sql.Types.OTHER).param("startsAt", start)
                .param("endsAt", start.plusMinutes(30)).update();
        return id;
    }

    @Test
    @DisplayName("GIVEN completed and future intervals WHEN listing past reservations THEN the filter includes intervals ending at the request time")
    void listsPastIntervalsIncludingThoseEndingNow() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var pastId = placeHold(resource, "customer-" + UUID.randomUUID(), "2027-01-11T08:00:00+02:00");
        placeHold(resource, "customer-" + UUID.randomUUID(), "2027-01-18T08:00:00+02:00");
        jdbc.sql("""
                UPDATE reservation SET status = 'CONFIRMED', starts_at = ?, ends_at = ?, blocking_end = ?
                WHERE organization_id = ? AND id = ?
                """).params(OffsetDateTime.parse("2027-01-04T04:30:00Z"),
                        OffsetDateTime.parse("2027-01-04T05:30:00Z"), OffsetDateTime.parse("2027-01-04T05:45:00Z"),
                        club.organizationId(), UUID.fromString(pastId)).update();

        mvc.perform(get(RESERVATIONS, club.organizationId()).with(as(club.subject())).param("past", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(pastId));
    }

    @Test
    @Transactional
    @DisplayName("GIVEN passed hold and approval deadlines WHEN an operator filters by status THEN overdue records have their effective states")
    void showsDeadlineOutcomesBeforeTheCleanupJobRuns() throws Exception {
        TestTransaction.end();
        var club = fixture.club();
        var resource = fixture.resource(club);
        var holdId = placeHold(resource, "customer-" + UUID.randomUUID(), "2027-01-11T08:00:00+02:00");
        var approvalId = placeHold(resource, "customer-" + UUID.randomUUID(), "2027-01-18T08:00:00+02:00");
        TestTransaction.start();
        var deadline = OffsetDateTime.parse("2027-01-04T05:30:00Z");
        jdbc.sql("UPDATE reservation SET hold_expires_at = ? WHERE organization_id = ? AND id = ?")
                .params(deadline, club.organizationId(), UUID.fromString(holdId)).update();
        jdbc.sql("""
                UPDATE reservation SET status = 'PENDING_APPROVAL', approval_deadline = ?
                WHERE organization_id = ? AND id = ?
                """).params(deadline, club.organizationId(), UUID.fromString(approvalId)).update();

        mvc.perform(get(RESERVATIONS, club.organizationId()).with(as(club.subject())).param("status", "EXPIRED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(holdId))
                .andExpect(jsonPath("$.items[0].status").value("EXPIRED"));
        mvc.perform(get(RESERVATIONS, club.organizationId()).with(as(club.subject())).param("status", "REJECTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(approvalId))
                .andExpect(jsonPath("$.items[0].status").value("REJECTED"));
        mvc.perform(get(RESERVATIONS, club.organizationId()).with(as(club.subject())).param("status", "HELD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    private String placeHold(UUID resource, String customer, String startsAt) throws Exception {
        var response = mvc.perform(post("/api/v1/reservations/holds").with(as(customer))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(APPLICATION_JSON).content("""
                                {"resourceId":"%s","sportId":"%s","startsAt":"%s","durationMinutes":60}
                                """.formatted(resource, PADEL, startsAt)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.id");
    }
}
