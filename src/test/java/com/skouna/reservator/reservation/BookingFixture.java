package com.skouna.reservator.reservation;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.identity.user.IdentityService;
import com.skouna.reservator.reservation.policy.BookingPolicyService;
import com.skouna.reservator.reservation.resource.ResourceSetupService;
import com.skouna.reservator.reservation.resource.ResourceSportConfigurationService;
import com.skouna.reservator.reservation.schedule.ResourceScheduleService;
import com.skouna.reservator.reservation.schedule.ScheduleTemplateService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

@TestConfiguration
public class BookingFixture {
    public static final String ISSUER = "https://identity.example.com";
    @Autowired IdentityService identity;
    @Autowired OrganizationService organizations;
    @Autowired VenueService venues;
    @Autowired BookingPolicyService policies;
    @Autowired ResourceSetupService setup;
    @Autowired ScheduleTemplateService templates;
    @Autowired ResourceScheduleService schedules;
    @Autowired ResourceSportConfigurationService sports;

    @Bean
    @Primary
    static TestClock testClock() {
        return new TestClock();
    }

    @Autowired TestClock time;

    public void advance(long minutes) {
        advance(Duration.ofMinutes(minutes));
    }

    public void advance(Duration elapsed) {
        time.now = time.now.plus(elapsed);
    }

    static class TestClock extends Clock {
        volatile Instant now = Instant.parse("2027-01-04T05:30:00Z");

        @Override public Instant instant() { return now; }
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return Clock.fixed(now, zone); }
    }

    public static RequestPostProcessor as(String subject) {
        return jwt().jwt(token -> token.issuer(ISSUER).subject(subject));
    }

    public UUID user(String subject) {
        return identity.resolve(new IdentityService.ResolveOidcIdentityCommand(ISSUER, subject)).userId();
    }

    public record Club(UUID organizationId, UUID venueId, UUID adminId, String subject) {}

    public Club club() {
        var subject = "admin-" + UUID.randomUUID();
        var admin = user(subject);
        var organization = organizations.provision(
                new OrganizationService.ProvisionOrganizationCommand("Athens Club", admin));
        var venue = venues.create(new VenueService.CreateVenueCommand(
                organization.organizationId(), "Central", new VenueService.AddressCommand(
                        "1 Ermou", null, "Athens", null, "10563", "GR"),
                BigDecimal.valueOf(38), BigDecimal.valueOf(23), "Europe/Athens", true));
        var club = new Club(organization.organizationId(), venue.id(), admin, subject);
        policy(club, "AUTO_CONFIRM");
        return club;
    }

    public void policy(Club club, String mode) {
        policies.configure(new BookingPolicyService.ConfigureBookingPolicyCommand(
                club.organizationId(), club.adminId(), "setup", 10, 30, 30, mode, 60, 30));
    }

    public UUID template(Club club, String start, String end) {
        return templates.create(new ScheduleTemplateService.CreateScheduleTemplateCommand(
                club.organizationId(), club.adminId(), UUID.randomUUID(), "setup",
                "Monday " + UUID.randomUUID(), List.of(new ScheduleTemplateService.WeeklyWindowCommand(
                        DayOfWeek.MONDAY, LocalTime.parse(start), LocalTime.parse(end), 0)))).id();
    }

    public UUID resource(Club club) {
        var resource = setup.createResource(new ResourceSetupService.CreateResourceCommand(
                club.organizationId(), club.venueId(), club.adminId(), UUID.randomUUID(),
                "setup", "Padel " + UUID.randomUUID(), null));
        schedules.assign(new ResourceScheduleService.AssignResourceScheduleCommand(
                club.organizationId(), club.venueId(), resource.id(),
                template(club, "08:00", "10:15"), club.adminId(), "setup"));
        sports.configure(new ResourceSportConfigurationService.ConfigureResourceSportCommand(
                club.organizationId(), club.venueId(), resource.id(), "padel",
                club.adminId(), "setup", List.of(90, 60), 30, 15));
        setup.activateResource(new ResourceSetupService.ActivateResourceCommand(
                club.organizationId(), club.venueId(), resource.id(), club.adminId(),
                UUID.randomUUID(), "setup"));
        return resource.id();
    }
}
