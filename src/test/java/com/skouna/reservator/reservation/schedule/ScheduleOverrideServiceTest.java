package com.skouna.reservator.reservation.schedule;

import com.skouna.reservator.exception.UnprocessableEntityException;
import com.skouna.reservator.reservation.BookingFixture;
import com.skouna.reservator.reservation.schedule.ScheduleTemplateService.WeeklyWindowResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
@Import(BookingFixture.class)
class ScheduleOverrideServiceTest {

    private static final UUID PADEL = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final LocalDate DATE = LocalDate.of(2027, 1, 4);
    private static final ZoneId ZONE = ZoneId.of("Europe/Athens");
    private static final List<WeeklyWindowResult> RECURRING = List.of(
            new WeeklyWindowResult(DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.of(9, 0), 0));

    @Autowired
    private BookingFixture fixture;

    @Autowired
    private ScheduleOverrideService overrides;

    @Test
    @DisplayName("GIVEN a resource belonging to another organization WHEN its dated hours are replaced THEN storage rejects the scope")
    void rejectsReplacingHoursAcrossOrganizations() {
        var organization = fixture.club();
        var otherOrganization = fixture.club();
        var resource = fixture.resource(organization);

        assertThatThrownBy(() -> overrides.replace(otherOrganization.organizationId(), resource, null, DATE, List.of()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("GIVEN split resource hours WHEN the same organization replaces them THEN a reused start keeps its new end and obsolete hours disappear")
    void replacesSplitHoursWithOverlappingStartTimes() {
        var organization = fixture.club();
        var otherOrganization = fixture.club();
        var resource = fixture.resource(organization);
        var otherResource = fixture.resource(otherOrganization);
        var overnight = new ScheduleOverrideService.Window(LocalTime.of(23, 0), LocalTime.of(1, 0), 1);
        var morning = new ScheduleOverrideService.Window(LocalTime.of(8, 0), LocalTime.of(10, 0), 0);
        var extendedMorning = new ScheduleOverrideService.Window(LocalTime.of(8, 0), LocalTime.of(11, 0), 0);
        var obsolete = new ScheduleOverrideService.Window(LocalTime.of(15, 0), LocalTime.of(18, 0), 0);

        var id = overrides.replace(organization.organizationId(), resource, null, DATE,
                List.of(overnight, obsolete, morning));
        var otherId = overrides.replace(otherOrganization.organizationId(), otherResource, null, DATE, List.of(obsolete));
        assertThat(overrides.findWindows(organization.organizationId(), resource, null, DATE))
                .containsExactly(morning, obsolete, overnight);

        assertThat(overrides.replace(organization.organizationId(), resource, null, DATE,
                List.of(overnight, extendedMorning))).isEqualTo(id);
        assertThat(overrides.findWindows(organization.organizationId(), resource, null, DATE))
                .containsExactly(extendedMorning, overnight);
        assertThat(overrides.findId(otherOrganization.organizationId(), resource, null, DATE)).isEmpty();
        assertThat(overrides.findId(otherOrganization.organizationId(), otherResource, null, DATE)).contains(otherId);
        assertThat(overrides.findWindows(otherOrganization.organizationId(), otherResource, null, DATE))
                .containsExactly(obsolete);
    }

    @Test
    @DisplayName("GIVEN recurring hours WHEN a dated resource override is replaced THEN starts use only the last replacement")
    void replacesResourceHoursForOneDateWithStableIdentity() {
        var organization = fixture.club();
        var resource = fixture.resource(organization);

        var overrideId = overrides.replace(organization.organizationId(), resource, null, DATE,
                List.of(new ScheduleOverrideService.Window(LocalTime.of(10, 0), LocalTime.of(11, 0), 0)));
        var replacementId = overrides.replace(organization.organizationId(), resource, null, DATE,
                List.of(new ScheduleOverrideService.Window(LocalTime.of(11, 0), LocalTime.of(12, 0), 0)));

        assertThat(replacementId).isEqualTo(overrideId);
        assertThat(overrides.findWindows(organization.organizationId(), resource, null, DATE))
                .containsExactly(new ScheduleOverrideService.Window(LocalTime.of(11, 0), LocalTime.of(12, 0), 0));
        assertThat(overrides.findWindows(organization.organizationId(), resource, null, DATE.plusDays(7))).isEmpty();
        assertThat(overrides.starts(organization.organizationId(), resource, PADEL,
                DATE, ZONE, RECURRING, List.of(), 30, List.of(60), 0))
                .containsExactly(new WeeklyAvailability.Start(
                        OffsetDateTime.parse("2027-01-04T11:00:00+02:00"), List.of(60)));
        assertThat(overrides.starts(organization.organizationId(), resource, PADEL,
                DATE.plusDays(7), ZONE, RECURRING, List.of(), 30, List.of(60), 0))
                .containsExactly(new WeeklyAvailability.Start(
                        OffsetDateTime.parse("2027-01-11T08:00:00+02:00"), List.of(60)));
    }

    @Test
    @DisplayName("GIVEN a sport without a recurring restriction WHEN its date is closed THEN that sport offers no starts")
    void distinguishesClosedSportFromNoRecurringRestriction() {
        var organization = fixture.club();
        var resource = fixture.resource(organization);

        overrides.replace(organization.organizationId(), resource, PADEL, DATE, List.of());

        assertThat(overrides.starts(organization.organizationId(), resource, PADEL,
                DATE, ZONE, RECURRING, List.of(), 30, List.of(60), 0)).isEmpty();
        assertThat(overrides.starts(organization.organizationId(), resource, PADEL,
                DATE.plusDays(7), ZONE, RECURRING, List.of(), 30, List.of(60), 0)).isNotEmpty();
    }

    @Test
    @DisplayName("GIVEN an overnight override WHEN the following date is closed THEN its hours stop at midnight")
    void appliesOvernightHoursAndStopsThemAtTheNextOverride() {
        var organization = fixture.club();
        var resource = fixture.resource(organization);
        var nextDay = DATE.plusDays(1);

        overrides.replace(organization.organizationId(), resource, null, DATE,
                List.of(new ScheduleOverrideService.Window(LocalTime.of(23, 0), LocalTime.of(1, 0), 1)));

        assertThat(overrides.starts(organization.organizationId(), resource, PADEL,
                nextDay, ZONE, RECURRING, List.of(), 30, List.of(60), 0))
                .containsExactly(new WeeklyAvailability.Start(
                        OffsetDateTime.parse("2027-01-05T00:00:00+02:00"), List.of(60)));

        overrides.replace(organization.organizationId(), resource, null, nextDay, List.of());

        assertThat(overrides.starts(organization.organizationId(), resource, PADEL,
                nextDay, ZONE, RECURRING, List.of(), 30, List.of(60), 0)).isEmpty();
        assertThat(overrides.starts(organization.organizationId(), resource, PADEL,
                DATE, ZONE, RECURRING, List.of(), 30, List.of(60), 0))
                .containsExactly(new WeeklyAvailability.Start(
                        OffsetDateTime.parse("2027-01-04T23:00:00+02:00"), List.of(60)));
    }

    @Test
    @DisplayName("GIVEN overlapping replacement windows WHEN an override is saved THEN validation rejects it")
    void rejectsOverlappingWindows() {
        var organization = fixture.club();
        var resource = fixture.resource(organization);

        assertThatThrownBy(() -> overrides.replace(
                        organization.organizationId(), resource, null, DATE,
                        List.of(
                                new ScheduleOverrideService.Window(LocalTime.of(10, 0), LocalTime.of(12, 0), 0),
                                new ScheduleOverrideService.Window(LocalTime.of(11, 0), LocalTime.of(13, 0), 0))))
                .isInstanceOf(UnprocessableEntityException.class);
    }
}
