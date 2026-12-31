package com.skouna.reservator.reservation.availability;

import com.skouna.reservator.reservation.BookingFixture;
import com.skouna.reservator.reservation.schedule.ScheduleOverrideService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.datasource.url="
        + "jdbc:h2:mem:availability-range;QUERY_STATISTICS=TRUE;QUERY_STATISTICS_MAX_ENTRIES=1000")
@Import(BookingFixture.class)
class AvailabilityRangeQueryTest {

    private static final UUID PADEL = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final LocalDate FROM = LocalDate.of(2027, 1, 4);

    @Autowired private BookingFixture fixture;
    @Autowired private AvailabilityService availability;
    @Autowired private ScheduleOverrideService overrides;
    @Autowired private JdbcClient jdbc;

    @Test
    @DisplayName("GIVEN two eligible resources WHEN browsing one and fourteen days THEN override SELECT count stays constant")
    void readsOverrideWindowsOncePerResourceForTheRange() {
        var club = fixture.club();
        var first = fixture.resource(club);
        var second = fixture.resource(club);
        var morning = new ScheduleOverrideService.Window(LocalTime.of(8, 0), LocalTime.of(10, 15), 0);
        for (var resource : List.of(first, second)) {
            overrides.replace(club.organizationId(), resource, null, FROM, List.of(morning));
            overrides.replace(club.organizationId(), resource, PADEL, FROM, List.of(morning));
        }

        int oneDay = countBrowseSelects(club.venueId(), FROM, first, second);
        int fourteenDays = countBrowseSelects(club.venueId(), FROM.plusDays(13), first, second);

        assertThat(oneDay).as("one joined override SELECT for each resource").isEqualTo(2);
        assertThat(fourteenDays).as("override SELECTs for fourteen days versus %s for one day", oneDay).isEqualTo(oneDay);
    }

    @Test
    @DisplayName("GIVEN overnight windows beyond both ends of a browse range WHEN padel hours narrow them THEN starts and buffered durations fit")
    void appliesOverridesOutsideBothBoundaries() {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var otherClub = fixture.club();
        var otherResource = fixture.resource(otherClub);
        var monday = FROM.plusWeeks(1);

        replace(club, resource, null, monday.minusDays(1), "23:40", "01:55", 1);
        replace(club, resource, PADEL, monday, "00:00", "01:55", 0);
        overrides.replace(club.organizationId(), resource, null, monday.plusDays(1), List.of());
        replace(club, resource, null, monday.plusDays(2), "22:30", "01:30", 1);
        replace(club, resource, PADEL, monday.plusDays(3), "00:00", "00:15", 0);
        overrides.replace(otherClub.organizationId(), otherResource, PADEL, monday, List.of());

        assertThat(availability.browse(club.venueId(), "padel", monday, monday.plusDays(2)).resources())
                .containsExactly(new VenueAvailability.Resource(resource, List.of(
                        start("2027-01-11T00:10:00+02:00", 60, 90),
                        start("2027-01-11T00:40:00+02:00", 60),
                        start("2027-01-13T22:30:00+02:00", 60, 90),
                        start("2027-01-13T23:00:00+02:00", 60))));
    }

    @Test
    @DisplayName("GIVEN override hours during the spring-forward gap WHEN browsing a range THEN starts omit nonexistent times and durations use elapsed time")
    void skipsNonexistentStartsInDatedHours() {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var springForward = LocalDate.of(2027, 3, 28);
        replace(club, resource, null, springForward, "02:00", "05:00", 0);

        var minutesUntilMarch = 56 * 24L * 60;
        fixture.advance(minutesUntilMarch);
        try {
            assertThat(availability.browse(club.venueId(), "padel", springForward.minusDays(2), springForward).resources())
                    .containsExactly(new VenueAvailability.Resource(resource, List.of(
                            start("2027-03-28T02:00:00+02:00", 60, 90),
                            start("2027-03-28T02:30:00+02:00", 60))));
        } finally {
            fixture.advance(-minutesUntilMarch);
        }
    }

    private void replace(BookingFixture.Club club, UUID resource, UUID sport, LocalDate date,
                         String start, String end, int endDayOffset) {
        overrides.replace(club.organizationId(), resource, sport, date, List.of(
                new ScheduleOverrideService.Window(LocalTime.parse(start), LocalTime.parse(end), endDayOffset)));
    }

    private static VenueAvailability.Start start(String time, Integer... durations) {
        return new VenueAvailability.Start(OffsetDateTime.parse(time), List.of(durations));
    }

    private int countBrowseSelects(UUID venue, LocalDate to, UUID first, UUID second) {
        int before = overrideSelectCount();
        var result = availability.browse(venue, "padel", FROM, to);
        assertThat(result.resources()).extracting(VenueAvailability.Resource::resourceId)
                .containsExactlyInAnyOrder(first, second);
        return overrideSelectCount() - before;
    }

    private int overrideSelectCount() {
        return jdbc.sql("""
                SELECT COALESCE(SUM(EXECUTION_COUNT), 0)
                FROM INFORMATION_SCHEMA.QUERY_STATISTICS
                WHERE LOWER(TRIM(SQL_STATEMENT)) LIKE 'select%'
                    AND LOWER(SQL_STATEMENT) LIKE ?
                """).param("%schedule_override%").query(Integer.class).single();
    }
}
