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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static com.skouna.reservator.reservation.BookingFixture.as;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(BookingFixture.class)
class ReservationAttendanceApiTest {

    private static final long MINUTES_UNTIL_END = 7 * 24 * 60 + 90;

    @Autowired
    MockMvc mvc;

    @Autowired
    BookingFixture fixture;

    @Autowired
    OrganizationService organizations;

    @Test
    @DisplayName("GIVEN a confirmed reservation WHEN staff records attendance just before and exactly at its end THEN only the ended visit can be marked")
    void recordsAttendanceAtTheExactEnd() throws Exception {
        var club = fixture.club();
        var reservationId = directBooking(club, fixture.user("attendance-customer"));
        var key = UUID.randomUUID();

        fixture.advance(MINUTES_UNTIL_END - 1);
        try {
            attendance(club, reservationId, club.subject(), key, """
                    {"attendance":"ATTENDED"}
                    """)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("INVALID_RESERVATION_STATE"));
        } finally {
            fixture.advance(1 - MINUTES_UNTIL_END);
        }

        fixture.advance(MINUTES_UNTIL_END);
        try {
            attendance(club, reservationId, club.subject(), key, """
                    {"attendance":"ATTENDED"}
                    """)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CONFIRMED"))
                    .andExpect(jsonPath("$.attendance").value("ATTENDED"));
        } finally {
            fixture.advance(-MINUTES_UNTIL_END);
        }
    }

    @Test
    @DisplayName("GIVEN recorded attendance WHEN staff corrects it THEN a reason is required and replay preserves the original outcome")
    void correctsAttendanceAndReplaysOriginalOutcome() throws Exception {
        var club = fixture.club();
        var customer = "correction-customer-" + UUID.randomUUID();
        var reservationId = directBooking(club, fixture.user(customer));
        var staff = "attendance-staff-" + UUID.randomUUID();
        organizations.addStaff(new OrganizationService.StaffMembershipCommand(
                club.organizationId(), club.adminId(), fixture.user(staff)));
        var initialKey = UUID.randomUUID();
        var correctionKey = UUID.randomUUID();

        fixture.advance(MINUTES_UNTIL_END);
        try {
            attendance(club, reservationId, staff, initialKey, """
                    {"attendance":"NO_SHOW"}
                    """)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.attendance").value("NO_SHOW"));

            attendance(club, reservationId, staff, correctionKey, """
                    {"attendance":"ATTENDED"}
                    """)
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.errors[0].pointer").value("/reasonCode"));

            attendance(club, reservationId, staff, correctionKey, """
                    {"attendance":"ATTENDED","reasonCode":"NEW_INFORMATION","note":"Internal attendance note"}
                    """)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.attendance").value("ATTENDED"));

            attendance(club, reservationId, staff, initialKey, """
                    {"attendance":"NO_SHOW"}
                    """)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.attendance").value("NO_SHOW"));

            mvc.perform(get("/api/v1/reservations/{id}", reservationId).with(as(customer)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.attendance").value("ATTENDED"))
                    .andExpect(content().string(not(containsString("Internal attendance note"))));

            mvc.perform(get("/api/v1/organizations/{org}/audit", club.organizationId())
                            .with(as(staff))
                            .param("action", "RESERVATION_ATTENDANCE_CORRECTED")
                            .param("targetId", reservationId.toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.items.length()").value(1))
                    .andExpect(jsonPath("$.items[0].actorId").value(fixture.user(staff).toString()))
                    .andExpect(jsonPath("$.items[0].occurredAt").value("2027-01-11T07:00:00Z"))
                    .andExpect(jsonPath("$.items[0].safeData").value("before=NO_SHOW;after=ATTENDED;reasonCode=NEW_INFORMATION"))
                    .andExpect(jsonPath("$.items[0].correlationId").value("attendance-test"))
                    .andExpect(content().string(not(containsString("Internal attendance note"))));
        } finally {
            fixture.advance(-MINUTES_UNTIL_END);
        }
    }

    @Test
    @DisplayName("GIVEN a foreign reservation or a customer caller WHEN recording attendance THEN the reservation is hidden")
    void hidesForeignReservationsAndCustomerCommands() throws Exception {
        var club = fixture.club();
        var otherClub = fixture.club();
        var customer = "attendance-owner-" + UUID.randomUUID();
        var reservationId = directBooking(club, fixture.user(customer));
        var payload = """
                {"attendance":"NO_SHOW"}
                """;

        attendance(otherClub, reservationId, otherClub.subject(), UUID.randomUUID(), payload)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        attendance(club, reservationId, customer, UUID.randomUUID(), payload)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    private UUID directBooking(BookingFixture.Club club, UUID customerId) throws Exception {
        var resource = fixture.resource(club);
        var result = mvc.perform(post("/api/v1/organizations/{org}/reservations/direct", club.organizationId())
                        .with(as(club.subject()))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "reservedForType": "USER",
                                  "reservedForId": "%s",
                                  "option": {
                                    "resourceId": "%s",
                                    "sportId": "00000000-0000-0000-0000-000000000001",
                                    "startsAt": "2027-01-11T08:00:00+02:00",
                                    "durationMinutes": 60
                                  }
                                }
                                """.formatted(customerId, resource)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(JsonPath.read(result.getResponse().getContentAsString(), "$.id"));
    }

    private ResultActions attendance(
            BookingFixture.Club club, UUID reservationId, String actorSubject, UUID key, String payload) throws Exception {
        return mvc.perform(post("/api/v1/organizations/{org}/reservations/{id}/attendance",
                        club.organizationId(), reservationId)
                .with(as(actorSubject))
                .header("Idempotency-Key", key.toString())
                .header("X-Correlation-ID", "attendance-test")
                .contentType(APPLICATION_JSON)
                .content(payload));
    }
}

