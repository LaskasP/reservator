package com.skouna.reservator.reservation.resource;

import com.skouna.reservator.catalog.resource.BookableResourceService;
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
class ResourceDeactivationApiTest {

    private static final String RESOURCE_PATH =
            "/api/v1/organizations/{organizationId}/venues/{venueId}/resources/{resourceId}";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    BookingFixture fixture;

    @Autowired
    BookableResourceService resources;

    @Test
    @DisplayName("GIVEN an active bookable resource WHEN its ADMIN deactivates it THEN it is ineligible for availability and the change is audited")
    void deactivatesResource() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);

        mockMvc.perform(put(RESOURCE_PATH + "/deactivation", club.organizationId(), club.venueId(), resource)
                        .with(as(club.subject())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.eligibleForAvailability").value(false));

        assertThat(resources.findActiveByVenue(club.organizationId(), club.venueId())).isEmpty();
        mockMvc.perform(get("/api/v1/organizations/{org}/audit", club.organizationId()).with(as(club.subject()))
                        .param("targetId", resource.toString()).param("action", "BOOKABLE_RESOURCE_DEACTIVATED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].actorId").value(club.adminId().toString()));
    }

    @Test
    @DisplayName("GIVEN a resource has been deactivated WHEN retrying its original activation THEN the original active result is returned without reactivating")
    void replaysOriginalResourceActivation() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var key = UUID.randomUUID();
        var activate = post(RESOURCE_PATH + "/activate", club.organizationId(), club.venueId(), resource)
                .with(as(club.subject())).header("Idempotency-Key", key);
        mockMvc.perform(activate)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.eligibleForAvailability").value(true));

        mockMvc.perform(put(RESOURCE_PATH + "/deactivation", club.organizationId(), club.venueId(), resource)
                        .with(as(club.subject())))
                .andExpect(status().isOk());

        mockMvc.perform(activate)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.eligibleForAvailability").value(true));
        assertThat(resources.get(club.organizationId(), club.venueId(), resource).active()).isFalse();
    }
}
