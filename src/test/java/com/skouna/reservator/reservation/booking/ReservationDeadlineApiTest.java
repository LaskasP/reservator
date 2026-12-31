package com.skouna.reservator.reservation.booking;

import com.jayway.jsonpath.JsonPath;
import com.skouna.reservator.reservation.BookingFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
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
class ReservationDeadlineApiTest {

    private static final String RESERVATIONS = "/api/v1/reservations";
    private static final String OPERATIONAL_RESERVATIONS = "/api/v1/organizations/{organizationId}/reservations";
    private static final String START = "2027-01-11T08:00:00+02:00";
    private static final Duration MICROSECOND = Duration.ofNanos(1_000);

    @Autowired MockMvc mvc;
    @Autowired BookingFixture fixture;
    @MockitoBean DeadlineCleanup cleanup;

    @ParameterizedTest(name = "{0} becomes {1} at the deadline")
    @CsvSource({"HELD, EXPIRED, 10", "PENDING_APPROVAL, REJECTED, 30"})
    @DisplayName("GIVEN cleanup is delayed WHEN a booking reaches its deadline THEN customer and operator reads agree with availability")
    void agreesAcrossReadsAndOccupancy(String active, String terminal, int minutesToDeadline) throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var owner = "customer-" + UUID.randomUUID();
        if ("PENDING_APPROVAL".equals(active)) {
            fixture.policy(club, "MANUAL_APPROVAL");
        }
        var response = hold(owner, resource).andExpect(status().isCreated()).andReturn().getResponse();
        String id = JsonPath.read(response.getContentAsString(), "$.id");
        if ("PENDING_APPROVAL".equals(active)) {
            mvc.perform(post(RESERVATIONS + "/{id}/complete", id).with(as(owner))
                            .header("Idempotency-Key", UUID.randomUUID()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value(active));
        }

        var before = Duration.ofMinutes(minutesToDeadline).minus(MICROSECOND);
        fixture.advance(before);
        try {
            expectState(club, owner, id, active, terminal, false);
            if ("HELD".equals(active)) {
                hold(owner, resource).andExpect(status().isConflict())
                        .andExpect(jsonPath("$.code").value("HOLD_LIMIT_EXCEEDED"));
            }
        } finally {
            fixture.advance(before.negated());
        }

        var deadline = Duration.ofMinutes(minutesToDeadline);
        fixture.advance(deadline);
        try {
            expectState(club, owner, id, terminal, active, true);
        } finally {
            fixture.advance(deadline.negated());
        }

        var after = deadline.plus(MICROSECOND);
        fixture.advance(after);
        try {
            expectState(club, owner, id, terminal, active, true);
            hold(owner, resource).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("HELD"));
        } finally {
            fixture.advance(after.negated());
        }
    }

    private void expectState(BookingFixture.Club club, String owner, String id,
                             String expected, String excluded, boolean available) throws Exception {
        mvc.perform(get(OPERATIONAL_RESERVATIONS, club.organizationId()).with(as(club.subject()))
                        .param("status", expected))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(id))
                .andExpect(jsonPath("$.items[0].status").value(expected));
        mvc.perform(get(OPERATIONAL_RESERVATIONS, club.organizationId()).with(as(club.subject()))
                        .param("status", excluded))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get(RESERVATIONS + "/{id}", id).with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(expected));
        var browse = mvc.perform(get("/api/v1/venues/{venueId}/availability", club.venueId()).with(as(owner))
                        .param("sportCode", "padel").param("from", "2027-01-11").param("to", "2027-01-11"))
                .andExpect(status().isOk());
        if (available) {
            browse.andExpect(jsonPath("$.resources[0].starts[0].startsAt").value(START));
        } else {
            browse.andExpect(jsonPath("$.resources").isEmpty());
        }
    }

    private ResultActions hold(String customer, UUID resource) throws Exception {
        return mvc.perform(post(RESERVATIONS + "/holds").with(as(customer))
                .header("Idempotency-Key", UUID.randomUUID()).contentType(APPLICATION_JSON).content("""
                        {"resourceId":"%s","sportId":"00000000-0000-0000-0000-000000000001",
                         "startsAt":"%s","durationMinutes":60}
                        """.formatted(resource, START)));
    }
}
