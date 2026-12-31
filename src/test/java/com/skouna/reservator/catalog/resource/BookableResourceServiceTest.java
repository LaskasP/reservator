package com.skouna.reservator.catalog.resource;

import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.exception.ResourceNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class BookableResourceServiceTest {

    @Autowired
    BookableResourceService resourceService;

    @Autowired
    VenueService venueService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("GIVEN a bookable resource WHEN resolving scope by resource ID THEN its organization and venue IDs are returned")
    void resolvesResourceScope() {
        var venue = createVenue();
        var resource = createResource(venue, "Court 1");

        assertThat(resourceService.resolveScope(resource.id()))
                .isEqualTo(new BookableResourceService.ResourceScope(venue.organizationId(), venue.id()));
    }

    @Test
    @DisplayName("GIVEN a bookable resource at another venue WHEN locking it in the requested venue THEN the resource is not found")
    void refusesToLockResourceOutsideVenue() {
        var venue = createVenue();
        var resource = createResource(venue, "Court 1");

        assertThatThrownBy(() -> resourceService.lock(venue.organizationId(), UUID.randomUUID(), resource.id()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("GIVEN active and inactive resources at a venue WHEN locking its resources THEN all are returned in database ID order")
    void locksAllVenueResourcesInOrder() {
        var venue = createVenue();
        var first = createResource(venue, "Court 1");
        var second = createResource(venue, "Court 2");
        resourceService.activate(venue.organizationId(), venue.id(), first.id());
        createResource(createVenue(), "Court 3");
        var expectedIds = Stream.of(first.id(), second.id())
                .sorted(Comparator.comparing(UUID::toString))
                .toList();

        assertThat(resourceService.lockAll(venue.organizationId(), venue.id()))
                .extracting(BookableResourceService.ResourceResult::id)
                .containsExactlyElementsOf(expectedIds);
    }

    @Test
    @DisplayName("GIVEN a venue at another organization WHEN creating its bookable resource THEN the venue is not found")
    void refusesToCreateResourceOutsideOrganization() {
        var venue = createVenue();
        var command = new BookableResourceService.CreateResourceCommand(
                UUID.randomUUID(), venue.id(), "Court 1", null);

        assertThatThrownBy(() -> resourceService.create(command)).isInstanceOf(ResourceNotFoundException.class);
    }

    private VenueService.VenueResult createVenue() {
        var organizationId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO reservator_organization (id, name) VALUES (?, ?)",
                organizationId, "Athens Sports Club");
        return venueService.create(new VenueService.CreateVenueCommand(
                organizationId,
                "Athens Venue",
                new VenueService.AddressCommand("10 Main Street", null, "Athens", null, "105 58", "GR"),
                new BigDecimal("37.983800"),
                new BigDecimal("23.727500"),
                "Europe/Athens",
                true));
    }

    private BookableResourceService.ResourceResult createResource(VenueService.VenueResult venue, String name) {
        return resourceService.create(new BookableResourceService.CreateResourceCommand(
                venue.organizationId(), venue.id(), name, null));
    }
}
