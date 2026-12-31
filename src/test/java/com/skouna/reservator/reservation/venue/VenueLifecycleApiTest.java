package com.skouna.reservator.reservation.venue;

import com.jayway.jsonpath.JsonPath;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.reservation.BookingFixture;
import com.skouna.reservator.reservation.booking.BlockService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

import static com.skouna.reservator.reservation.BookingFixture.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(BookingFixture.class)
@Transactional
class VenueLifecycleApiTest {

    private static final String VENUE_PATH = "/api/v1/organizations/{organizationId}/venues/{venueId}";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    BookingFixture fixture;

    @Autowired
    VenueService venues;

    @Autowired
    BlockService blocks;

    @Test
    @DisplayName("GIVEN an active venue WHEN its ADMIN deactivates it THEN it is hidden from availability and the change is audited")
    void deactivatesVenue() throws Exception {
        var club = fixture.club();

        mockMvc.perform(put(VENUE_PATH + "/active", club.organizationId(), club.venueId())
                        .with(as(club.subject()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"active":false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        assertThat(venues.findActiveForAvailability(club.venueId())).isEmpty();
        mockMvc.perform(get("/api/v1/organizations/{org}/audit", club.organizationId()).with(as(club.subject()))
                        .param("targetId", club.venueId().toString()).param("action", "VENUE_DEACTIVATED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].actorId").value(club.adminId().toString()));
    }

    @Test
    @DisplayName("GIVEN a newly created venue was deactivated WHEN retrying its creation THEN the original active result is returned")
    void replaysOriginalVenueCreation() throws Exception {
        var club = fixture.club();
        var key = UUID.randomUUID().toString();
        var create = post("/api/v1/organizations/{organizationId}/venues", club.organizationId())
                .with(as(club.subject()))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"North Venue","address":{"line1":"1 Ermou Street","city":"Athens",
                        "postalCode":"10563","countryCode":"GR"},"latitude":38,"longitude":23,
                        "timeZone":"Europe/Athens","active":true}
                        """);
        var original = mockMvc.perform(create).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String venueId = JsonPath.read(original, "$.id");

        mockMvc.perform(put(VENUE_PATH + "/active", club.organizationId(), venueId)
                        .with(as(club.subject()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"active":false}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(create).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(venueId))
                .andExpect(jsonPath("$.active").value(true));
        assertThat(venues.findActiveForAvailability(UUID.fromString(venueId))).isEmpty();
    }

    @Test
    @DisplayName("GIVEN an inactive venue with no future activity WHEN correcting its time zone THEN the new zone is saved and both zones are audited")
    void correctsInactiveVenueTimeZone() throws Exception {
        var club = fixture.club();
        setActive(club, false);

        mockMvc.perform(correctZone(club, UUID.randomUUID(), "Europe/Rome"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeZone").value("Europe/Rome"));

        assertThat(venues.get(club.organizationId(), club.venueId()).timeZone()).isEqualTo("Europe/Rome");
        mockMvc.perform(get("/api/v1/organizations/{org}/audit", club.organizationId()).with(as(club.subject()))
                        .param("targetId", club.venueId().toString()).param("action", "VENUE_TIME_ZONE_CORRECTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].actorId").value(club.adminId().toString()))
                .andExpect(jsonPath("$.items[0].safeData").value(org.hamcrest.Matchers.containsString("Europe/Athens")))
                .andExpect(jsonPath("$.items[0].safeData").value(org.hamcrest.Matchers.containsString("Europe/Rome")));
    }

    @Test
    @DisplayName("GIVEN an active venue WHEN correcting its time zone THEN the correction is blocked")
    void refusesToCorrectActiveVenue() throws Exception {
        var club = fixture.club();

        mockMvc.perform(correctZone(club, UUID.randomUUID(), "Europe/Rome"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VENUE_TIME_ZONE_CHANGE_BLOCKED"));
    }

    @Test
    @DisplayName("GIVEN an inactive venue with a future resource block WHEN correcting its time zone THEN the correction is blocked")
    void refusesToCorrectVenueWithFutureBlock() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        setActive(club, false);
        var startsAt = OffsetDateTime.parse("2027-01-11T08:00:00+02:00");
        blocks.create(club.organizationId(), club.venueId(), resource, club.adminId(),
                UUID.randomUUID(), "future-block", new BlockService.Request(startsAt, startsAt.plusHours(1), "Maintenance"));

        mockMvc.perform(correctZone(club, UUID.randomUUID(), "Europe/Rome"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VENUE_TIME_ZONE_CHANGE_BLOCKED"));
    }

    @Test
    @DisplayName("GIVEN a successful time-zone correction WHEN retrying after venue activation THEN the original correction is returned")
    void replaysTimeZoneCorrectionAfterActivation() throws Exception {
        var club = fixture.club();
        var key = UUID.randomUUID();
        setActive(club, false);
        mockMvc.perform(correctZone(club, key, "Europe/Rome")).andExpect(status().isOk());
        setActive(club, true);

        mockMvc.perform(correctZone(club, key, "Europe/Rome"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeZone").value("Europe/Rome"))
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    @DisplayName("GIVEN a venue with a past confirmed reservation WHEN correcting the venue time zone THEN the reservation retains its original zone")
    void preservesPastReservationZone() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var customer = "past-reservation-owner";
        var hold = mockMvc.perform(post("/api/v1/reservations/holds")
                        .with(as(customer))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"resourceId":"%s","sportId":"00000000-0000-0000-0000-000000000001",
                                "startsAt":"2027-01-11T08:00:00+02:00","durationMinutes":60}
                                """.formatted(resource)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String reservationId = JsonPath.read(hold, "$.id");
        mockMvc.perform(post("/api/v1/reservations/{reservationId}/complete", reservationId)
                        .with(as(customer))
                        .header("Idempotency-Key", UUID.randomUUID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        setActive(club, false);

        fixture.advance(8 * 24 * 60);
        try {
            mockMvc.perform(correctZone(club, UUID.randomUUID(), "Europe/Rome")).andExpect(status().isOk());
            mockMvc.perform(get("/api/v1/reservations/{reservationId}", reservationId).with(as(customer)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.zoneId").value("Europe/Athens"))
                    .andExpect(jsonPath("$.startsAt").value("2027-01-11T06:00:00Z"));
        } finally {
            fixture.advance(-8 * 24 * 60);
        }
    }

    private void setActive(BookingFixture.Club club, boolean active) throws Exception {
        mockMvc.perform(put(VENUE_PATH + "/active", club.organizationId(), club.venueId())
                        .with(as(club.subject()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":" + active + "}"))
                .andExpect(status().isOk());
    }

    private MockHttpServletRequestBuilder correctZone(BookingFixture.Club club, UUID key, String zone) {
        return post(VENUE_PATH + "/time-zone-corrections", club.organizationId(), club.venueId())
                .with(as(club.subject()))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"timeZone\":\"" + zone + "\"}");
    }
}
