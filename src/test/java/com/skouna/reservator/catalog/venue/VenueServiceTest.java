package com.skouna.reservator.catalog.venue;

import com.skouna.reservator.exception.ResourceNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class VenueServiceTest {

    @Autowired
    VenueService venueService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("GIVEN an active venue at an inactive organization WHEN resolving organization scope THEN the venue is excluded")
    void excludesInactiveOrganizationFromScopeResolution() {
        var venue = createVenue(false, true);

        assertThat(venueService.findActiveVenueOrganization(venue.id())).isEmpty();
    }

    @Test
    @DisplayName("GIVEN an active venue at an active organization WHEN resolving availability THEN its organization and time zone are returned")
    void resolvesAvailabilityVenue() {
        var venue = createVenue(true, true);

        assertThat(venueService.findActiveForAvailability(venue.id()))
                .contains(new VenueService.AvailabilityVenue(venue.organizationId(), "Europe/Athens"));
    }

    @Test
    @DisplayName("GIVEN a venue at another organization WHEN locking it in the requested organization THEN the venue is not found")
    void refusesToLockVenueOutsideOrganization() {
        var venue = createVenue(true, true);

        assertThatThrownBy(() -> venueService.lock(UUID.randomUUID(), venue.id()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private VenueService.VenueResult createVenue(boolean organizationActive, boolean venueActive) {
        var organizationId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO reservator_organization (id, name, active) VALUES (?, ?, ?)",
                organizationId, "Athens Sports Club", organizationActive);
        return venueService.create(new VenueService.CreateVenueCommand(
                organizationId,
                "Athens Venue",
                new VenueService.AddressCommand("10 Main Street", null, "Athens", null, "105 58", "GR"),
                new BigDecimal("37.983800"),
                new BigDecimal("23.727500"),
                "Europe/Athens",
                venueActive));
    }
}
