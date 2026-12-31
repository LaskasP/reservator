package com.skouna.reservator.reservation.availability;

import com.skouna.reservator.reservation.BookingFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(BookingFixture.class)
class AvailabilityApiTest {
    private static final String PATH = "/api/v1/venues/{venueId}/availability";

    @Autowired
    MockMvc mvc;

    @Autowired
    BookingFixture fixture;

    @Test
    @DisplayName("GIVEN two active resources WHEN a customer browses fourteen days THEN each includes only valid starts and durations in venue time")
    void browsesWeeklyOptions() throws Exception {
        var club = fixture.club();
        var first = fixture.resource(club);
        var second = fixture.resource(club);

        mvc.perform(get(PATH, club.venueId()).with(BookingFixture.as("customer"))
                        .param("sportCode", "padel")
                        .param("from", "2027-01-04").param("to", "2027-01-17"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.venueId").value(club.venueId().toString()))
                .andExpect(jsonPath("$.sportId").isNotEmpty())
                .andExpect(jsonPath("$.resources[*].resourceId").value(
                        org.hamcrest.Matchers.containsInAnyOrder(first.toString(), second.toString())))
                .andExpect(jsonPath("$.resources[0].starts.length()").value(6))
                .andExpect(jsonPath("$.resources[0].starts[0].startsAt").value("2027-01-04T08:00:00+02:00"))
                .andExpect(jsonPath("$.resources[0].starts[0].allowedDurationsMinutes").value(
                        org.hamcrest.Matchers.contains(60, 90)))
                .andExpect(jsonPath("$.resources[0].starts[2].allowedDurationsMinutes").value(
                        org.hamcrest.Matchers.contains(60)))
                .andExpect(jsonPath("$.resources[1].starts[5].startsAt").value("2027-01-11T09:00:00+02:00"));
    }

    @Test
    @DisplayName("GIVEN an unknown sport WHEN browsing an empty venue THEN the customer receives a safe resource error")
    void rejectsUnknownSport() throws Exception {
        mvc.perform(get(PATH, fixture.club().venueId()).with(jwt())
                        .param("sportCode", "unknown")
                        .param("from", "2027-01-04").param("to", "2027-01-04"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("GIVEN a missing local date WHEN browsing availability THEN the request is malformed")
    void requiresDates() throws Exception {
        mvc.perform(get(PATH, UUID.randomUUID()).with(jwt())
                        .param("sportCode", "padel").param("from", "2027-01-04"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    @DisplayName("GIVEN a customer WHEN browsing fifteen inclusive dates THEN the API reports an invalid date range")
    void rejectsLongRange() throws Exception {
        mvc.perform(get(PATH, UUID.randomUUID()).with(jwt())
                        .param("sportCode", "padel")
                        .param("from", "2027-01-04").param("to", "2027-01-18"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].pointer").value("/to"));
    }
}
