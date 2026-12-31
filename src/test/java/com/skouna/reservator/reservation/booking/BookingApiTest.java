package com.skouna.reservator.reservation.booking;

import com.jayway.jsonpath.JsonPath;
import com.skouna.reservator.reservation.BookingFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.util.UUID;

import static com.skouna.reservator.reservation.BookingFixture.as;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(BookingFixture.class)
class BookingApiTest {
    static final String HOLDS = "/api/v1/reservations/holds";
    static final String START = "2027-01-11T08:00:00+02:00";
    static final String PADEL = "00000000-0000-0000-0000-000000000001";

    @Autowired MockMvc mvc;
    @Autowired BookingFixture fixture;
    @Autowired DeadlineCleanup cleanup;
    @Autowired org.springframework.jdbc.core.simple.JdbcClient jdbc;

    @Test
    @DisplayName("GIVEN a customer and a free start WHEN placing and retrying a hold THEN one exclusive result is returned and availability removes overlapping options")
    void holdsAndReplays() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var key = UUID.randomUUID();
        var first = hold("customer", resource, key).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("HELD"))
                .andExpect(jsonPath("$.holdExpiresAt").value("2027-01-04T05:40:00Z"))
                .andExpect(jsonPath("$.endsAt").value("2027-01-11T07:00:00Z"));
        var id = id(first);
        hold("customer", resource, key).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id));
        hold("competitor", resource, UUID.randomUUID()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_UNAVAILABLE"))
                .andExpect(jsonPath("$.reservationId").doesNotExist());
        browse(club).andExpect(jsonPath("$.resources").isEmpty());
    }

    @Test
    @DisplayName("GIVEN an active hold WHEN the customer tries another resource THEN the limit applies only in that organization")
    void limitsHoldsPerOrganization() throws Exception {
        var club = fixture.club();
        var key = UUID.randomUUID();
        hold("customer", fixture.resource(club), key).andExpect(status().isCreated());
        var other = fixture.resource(club);
        hold("customer", other, key).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        hold("customer", other, UUID.randomUUID()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HOLD_LIMIT_EXCEEDED"));
        hold("customer", fixture.resource(fixture.club()), UUID.randomUUID()).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("GIVEN a hold WHEN its owner completes then cancels THEN the original policy and retry result survive and the start reopens")
    void completesAndCancels() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var key = UUID.randomUUID();
        var id = id(hold("owner", resource, key).andExpect(status().isCreated()));
        var path = "/api/v1/reservations/" + id;
        fixture.policy(club, "MANUAL_APPROVAL");
        command(path + "/complete", "other", UUID.randomUUID(), "")
                .andExpect(status().isNotFound());
        command(path + "/complete", "owner", UUID.randomUUID(), "")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));
        hold("owner", resource, key).andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("HELD"));
        command(path + "/cancel", "owner", UUID.randomUUID(), "")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        browse(club).andExpect(jsonPath("$.resources[0].starts.length()").value(3));
        command(path + "/complete", "owner", UUID.randomUUID(), "")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_RESERVATION_STATE"));
    }

    @Test
    @DisplayName("GIVEN a hold at its exact expiry WHEN completing or browsing before cleanup THEN completion fails and the interval is available again")
    void expiresWithoutCleanup() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var id = id(hold("expiry", resource, UUID.randomUUID()).andExpect(status().isCreated()));
        fixture.advance(10);
        try {
            command("/api/v1/reservations/" + id + "/complete", "expiry", UUID.randomUUID(), "")
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HOLD_EXPIRED"));
            browse(club).andExpect(jsonPath("$.resources[0].starts.length()").value(3));
            mvc.perform(get("/api/v1/reservations/{id}", id).with(as("expiry")))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("EXPIRED"));
        } finally {
            fixture.advance(-10);
        }
    }

    @Test
    @DisplayName("GIVEN an authorized operator WHEN directly booking a guest THEN the result is confirmed and the resource remains exclusive until staff cancellation")
    void directBooking() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        fixture.policy(club, "MANUAL_APPROVAL");
        var path = "/api/v1/organizations/" + club.organizationId() + "/reservations";
        var body = """
                {"reservedForType":"GUEST","reservedForId":"guest-73","option":{
                "resourceId":"%s","sportId":"%s","startsAt":"%s","durationMinutes":60}}
                """.formatted(resource, PADEL, START);
        command(path + "/direct", "outsider", UUID.randomUUID(), body).andExpect(status().isNotFound());
        var result = command(path + "/direct", club.subject(), UUID.randomUUID(), body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.reservedForId").value("guest-73"));
        var cancel = path + "/" + id(result) + "/cancel";
        hold("customer", resource, UUID.randomUUID()).andExpect(status().isConflict());
        command(cancel, club.subject(), UUID.randomUUID(), "{}").andExpect(status().isUnprocessableContent());
        command(cancel, club.subject(), UUID.randomUUID(), "{\"reasonCode\":\"CUSTOMER_REQUEST\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        hold("customer", resource, UUID.randomUUID()).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("GIVEN a manual policy WHEN the owner completes and staff approves THEN the reservation stays exclusive and privileged notes stay private")
    void approvesPendingReservation() throws Exception {
        var club = fixture.club();
        fixture.policy(club, "MANUAL_APPROVAL");
        var resource = fixture.resource(club);
        var id = id(hold("manual", resource, UUID.randomUUID()));
        command("/api/v1/reservations/" + id + "/complete", "manual", UUID.randomUUID(), "")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.approvalDeadline").value("2027-01-04T06:00:00Z"));
        var path = "/api/v1/organizations/" + club.organizationId() + "/reservations/" + id;
        command(path + "/approve", club.subject(), UUID.randomUUID(), "")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));
        command(path + "/reject", club.subject(), UUID.randomUUID(), "{\"reasonCode\":\"OTHER\"}")
                .andExpect(status().isConflict());
        browse(club).andExpect(jsonPath("$.resources").isEmpty());
    }

    @Test
    @DisplayName("GIVEN completion computes a deadline with sub-microsecond precision WHEN the result is read and replayed THEN both return the stored deadline")
    void replaysApprovalDeadlineAtDatabasePrecision() throws Exception {
        var club = fixture.club();
        fixture.policy(club, "MANUAL_APPROVAL");
        var owner = "customer-" + UUID.randomUUID();
        var id = id(hold(owner, fixture.resource(club), UUID.randomUUID()).andExpect(status().isCreated()));
        var path = "/api/v1/reservations/" + id;
        var key = UUID.randomUUID();
        var elapsed = Duration.ofNanos(1_234);
        fixture.advance(elapsed);
        try {
            var deadline = "2027-01-04T06:00:00.000001Z";
            command(path + "/complete", owner, key, "").andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                    .andExpect(jsonPath("$.approvalDeadline").value(deadline));
            mvc.perform(get(path).with(as(owner))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.approvalDeadline").value(deadline));
            command(path + "/complete", owner, key, "").andExpect(status().isOk())
                    .andExpect(jsonPath("$.approvalDeadline").value(deadline));
        } finally {
            fixture.advance(elapsed.negated());
        }
    }

    @Test
    @DisplayName("GIVEN a hold and its buffer WHEN an admin blocks the venue THEN conflicts are private and a later valid block hides new resources too")
    void blocksVenue() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var id = id(hold("blocked", resource, UUID.randomUUID()));
        var path = "/api/v1/organizations/" + club.organizationId() + "/venues/" + club.venueId() + "/blocks";
        var body = """
                {"startsAt":"2027-01-11T09:00:00+02:00","endsAt":"2027-01-11T10:15:00+02:00","reason":"Maintenance"}
                """;
        var key = UUID.randomUUID();
        command(path, club.subject(), key, body).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_BLOCK_CONFLICT"))
                .andExpect(jsonPath("$.conflictingReservationIds[0]").value(id));
        command("/api/v1/reservations/" + id + "/cancel", "blocked", UUID.randomUUID(), "")
                .andExpect(status().isOk());
        command(path, club.subject(), key, body).andExpect(status().isCreated());
        var added = fixture.resource(club);
        browse(club).andExpect(jsonPath("$.resources").isEmpty());
        hold("customer", added, UUID.randomUUID()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_UNAVAILABLE"))
                .andExpect(jsonPath("$.conflictingReservationIds").doesNotExist());
    }

    @Test
    @DisplayName("GIVEN a hold WHEN an admin previews and applies a closure THEN only the applied change removes starts and the hold survives")
    void overrides() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var id = id(hold("override", resource, UUID.randomUUID()));
        var path = "/api/v1/organizations/" + club.organizationId() + "/venues/" + club.venueId()
                + "/resources/" + resource + "/overrides/2027-01-11";
        var body = "{\"windows\":[]}";
        mvc.perform(put(path).with(as("outsider")).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
        mvc.perform(put(path).param("preview", "true").with(as(club.subject())).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.applied").value(false))
                .andExpect(jsonPath("$.impactedReservationIds[0]").value(id));
        command("/api/v1/reservations/" + id + "/cancel", "override", UUID.randomUUID(), "")
                .andExpect(status().isOk());
        browse(club).andExpect(jsonPath("$.resources[0].starts.length()").value(3));
        var newId = id(hold("override", resource, UUID.randomUUID()));
        var result = mvc.perform(put(path).with(as(club.subject())).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.applied").value(true))
                .andExpect(jsonPath("$.impactedReservationIds[0]").value(newId));
        mvc.perform(put(path).with(as(club.subject())).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id(result)));
        command("/api/v1/reservations/" + newId + "/complete", "override", UUID.randomUUID(), "")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));
        command("/api/v1/reservations/" + newId + "/cancel", "override", UUID.randomUUID(), "")
                .andExpect(status().isOk());
        browse(club).andExpect(jsonPath("$.resources").isEmpty());
        hold("customer", resource, UUID.randomUUID()).andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("GIVEN pending approval at its deadline WHEN staff approves and cleanup runs twice THEN timeout frees the slot and is recorded once")
    void expiresApproval() throws Exception {
        var club = fixture.club();
        fixture.policy(club, "MANUAL_APPROVAL");
        var id = id(hold("waiting", fixture.resource(club), UUID.randomUUID()));
        command("/api/v1/reservations/" + id + "/complete", "waiting", UUID.randomUUID(), "")
                .andExpect(status().isOk());
        fixture.advance(30);
        try {
            browse(club).andExpect(jsonPath("$.resources[0].starts.length()").value(3));
            command("/api/v1/organizations/" + club.organizationId() + "/reservations/" + id + "/approve",
                    club.subject(), UUID.randomUUID(), "").andExpect(status().isConflict());
            mvc.perform(get("/api/v1/reservations/{id}", id).with(as("waiting")))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
            cleanup.run();
            cleanup.run();
            org.assertj.core.api.Assertions.assertThat(jdbc.sql("""
                    SELECT reason_code FROM reservation_transition WHERE reservation_id = ? AND to_status = 'REJECTED'
                    """).param(UUID.fromString(id)).query(String.class).list()).containsExactly("APPROVAL_TIMEOUT");
        } finally {
            fixture.advance(-30);
        }
    }

    @Test
    @DisplayName("GIVEN a pending booking WHEN an operator rejects it twice with the same key THEN the outcome is stable and notes are private")
    void rejects() throws Exception {
        var club = fixture.club();
        fixture.policy(club, "MANUAL_APPROVAL");
        var id = id(hold("pending", fixture.resource(club), UUID.randomUUID()));
        var path = "/api/v1/reservations/" + id;
        command(path + "/complete", "pending", UUID.randomUUID(), "").andExpect(status().isOk());
        var reject = "/api/v1/organizations/" + club.organizationId() + "/reservations/" + id + "/reject";
        var key = UUID.randomUUID();
        var reason = "{\"reasonCode\":\"OTHER\",\"note\":\"private\"}";
        command(reject, "pending", key, reason).andExpect(status().isNotFound());
        command(reject, club.subject(), key, "{}").andExpect(status().isUnprocessableContent());
        command(reject, club.subject(), key, reason).andExpect(status().isOk());
        command(reject, club.subject(), key, reason).andExpect(status().isOk());
        mvc.perform(get(path).with(as("pending")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.note").doesNotExist());
        browse(club).andExpect(jsonPath("$.resources[0].starts.length()").value(3));
    }

    @Test
    @DisplayName("GIVEN a confirmed booking WHEN the owner cancels at the exact cutoff THEN the reservation stays confirmed")
    void exactCutoff() throws Exception {
        var club = fixture.club();
        var id = id(hold("cutoff", fixture.resource(club), UUID.randomUUID()));
        var path = "/api/v1/reservations/" + id;
        command(path + "/complete", "cutoff", UUID.randomUUID(), "").andExpect(status().isOk());
        long minutes = 7 * 24 * 60 - 30;
        fixture.advance(minutes);
        try {
            command(path + "/cancel", "cutoff", UUID.randomUUID(), "")
                    .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("CANCELLATION_WINDOW_CLOSED"));
            mvc.perform(get(path).with(as("cutoff"))).andExpect(jsonPath("$.status").value("CONFIRMED"));
        } finally {
            fixture.advance(-minutes);
        }
    }

    @Test
    @DisplayName("GIVEN a registered customer WHEN staff books by upper-case UUID THEN the owner can access the original result")
    void directUserBooking() throws Exception {
        var club = fixture.club();
        var user = fixture.user("registered");
        var resource = fixture.resource(club);
        var path = "/api/v1/organizations/" + club.organizationId() + "/reservations/direct";
        var body = """
                {"reservedForType":"USER","reservedForId":"%s","option":{
                "resourceId":"%s","sportId":"%s","startsAt":"%s","durationMinutes":60}}
                """.formatted(user.toString().toUpperCase(java.util.Locale.ROOT), resource, PADEL, START);
        var key = UUID.randomUUID();
        var id = id(command(path, club.subject(), key, body).andExpect(status().isCreated()));
        command(path, club.subject(), key, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id));
        mvc.perform(get("/api/v1/reservations/{id}", id).with(as("registered")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.reservedForId").doesNotExist());
    }

    @Test
    @DisplayName("GIVEN a sport closure with an existing hold WHEN replacing hours on the preceding day THEN the unrelated booking is excluded from warnings")
    void ignoresUnrelatedClosures() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var id = id(hold("impact", resource, UUID.randomUUID()));
        var path = "/api/v1/organizations/" + club.organizationId() + "/venues/" + club.venueId()
                + "/resources/" + resource;
        mvc.perform(put(path + "/sports/" + PADEL + "/overrides/2027-01-11")
                        .with(as(club.subject())).contentType(APPLICATION_JSON).content("{\"windows\":[]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.impactedReservationIds[0]").value(id));
        mvc.perform(put(path + "/overrides/2027-01-10")
                        .with(as(club.subject())).contentType(APPLICATION_JSON).content("{\"windows\":[]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.impactedReservationIds").isEmpty());
    }

    @Test
    @DisplayName("GIVEN the published booking API WHEN a client reads OpenAPI THEN hold and staff commands document conflicts and their scoped paths")
    void bookingContract() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/reservations/holds'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/reservations/holds'].post.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/organizations/{organizationId}/reservations/{id}/approve'].post.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/organizations/{organizationId}/venues/{venueId}/blocks'].post.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}/sports/{sportId}/overrides/{date}'].put").exists());
    }

    @Test
    @DisplayName("GIVEN many split windows WHEN an admin replaces dated hours THEN the full audit snapshot is saved without truncation")
    void manyWindows() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var path = "/api/v1/organizations/" + club.organizationId() + "/venues/" + club.venueId()
                + "/resources/" + resource + "/overrides/2027-01-11";
        var body = java.util.stream.IntStream.range(0, 96).mapToObj(index -> {
            var start = java.time.LocalTime.MIDNIGHT.plusMinutes(index * 15L);
            return """
                    {"startTime":"%s","endTime":"%s","endDayOffset":0}
                    """.formatted(start, start.plusMinutes(10));
        }).collect(java.util.stream.Collectors.joining(",", "{\"windows\":[", "]}"));
        var result = mvc.perform(put(path).with(as(club.subject())).contentType(APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/organizations/{org}/audit", club.organizationId())
                        .with(as(club.subject())).param("targetId", id(result)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].safeData").value(org.hamcrest.Matchers.containsString("23:55")));
    }

    @Test
    @DisplayName("GIVEN a staff resource block ending at opening WHEN staff retries and a customer holds THEN the boundary stays bookable and venue scope is denied")
    void blockBoundary() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var org = "/api/v1/organizations/" + club.organizationId();
        var staff = fixture.user("front-desk");
        mvc.perform(put(org + "/staff/" + staff).with(as(club.subject()))).andExpect(status().isNoContent());
        var venue = org + "/venues/" + club.venueId();
        var path = venue + "/resources/" + resource + "/blocks";
        var body = """
                {"startsAt":"2027-01-10T23:00:00+02:00","endsAt":"2027-01-11T08:00:00+02:00","reason":"Repairs"}
                """;
        var key = UUID.randomUUID();
        command(venue + "/blocks", "front-desk", key, body).andExpect(status().isNotFound());
        var id = id(command(path, "front-desk", key, body).andExpect(status().isCreated()));
        command(path, "front-desk", key, body).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        hold("adjacent", resource, UUID.randomUUID()).andExpect(status().isCreated());
    }

    private ResultActions browse(BookingFixture.Club club) throws Exception {
        return mvc.perform(get("/api/v1/venues/{id}/availability", club.venueId()).with(as("customer"))
                        .param("sportCode", "padel").param("from", "2027-01-11").param("to", "2027-01-11"))
                .andExpect(status().isOk());
    }

    private ResultActions hold(String customer, UUID resource, UUID key) throws Exception {
        return command(HOLDS, customer, key, """
                {"resourceId":"%s","sportId":"%s","startsAt":"%s","durationMinutes":60}
                """.formatted(resource, PADEL, START));
    }

    private ResultActions command(String path, String actor, UUID key, String body) throws Exception {
        return mvc.perform(post(path).with(as(actor)).header("Idempotency-Key", key)
                .contentType(APPLICATION_JSON).content(body));
    }

    private String id(ResultActions response) throws Exception {
        return JsonPath.read(response.andReturn().getResponse().getContentAsString(), "$.id");
    }

}
