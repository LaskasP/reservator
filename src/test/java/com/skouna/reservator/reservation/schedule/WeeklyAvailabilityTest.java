package com.skouna.reservator.reservation.schedule;

import com.skouna.reservator.reservation.schedule.ScheduleTemplateService.WeeklyWindowResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WeeklyAvailabilityTest {

    private static final LocalDate DATE = LocalDate.of(2026, 7, 15);
    private static final ZoneId ZONE = ZoneId.of("Europe/Athens");

    @Test
    @DisplayName("GIVEN a weekly resource window WHEN starts are generated THEN each duration fits with its buffer")
    void fitsDurationAndBufferInResourceWindow() {
        var windows = List.of(window(DayOfWeek.WEDNESDAY, "18:10", "20:10"));

        var starts = WeeklyAvailability.starts(DATE, ZONE, windows, List.of(), 30, List.of(60, 90), 30);

        assertThat(starts).containsExactly(
                new WeeklyAvailability.Start(OffsetDateTime.parse("2026-07-15T18:10:00+03:00"), List.of(60, 90)),
                new WeeklyAvailability.Start(OffsetDateTime.parse("2026-07-15T18:40:00+03:00"), List.of(60)));
    }

    @Test
    @DisplayName("GIVEN sport restrictions WHEN starts are generated THEN the resource grid and restriction boundaries both apply")
    void restrictsStartsAndDurationsWithoutShiftingTheGrid() {
        var windows = List.of(window(DayOfWeek.WEDNESDAY, "18:10", "20:10"));
        var restrictions = List.of(
                window(DayOfWeek.WEDNESDAY, "18:30", "19:50"),
                window(DayOfWeek.THURSDAY, "18:00", "20:30"));

        var starts = WeeklyAvailability.starts(DATE, ZONE, windows, restrictions, 30, List.of(30, 60), 10);

        assertThat(starts).containsExactly(
                new WeeklyAvailability.Start(OffsetDateTime.parse("2026-07-15T18:40:00+03:00"), List.of(30, 60)),
                new WeeklyAvailability.Start(OffsetDateTime.parse("2026-07-15T19:10:00+03:00"), List.of(30)));
        assertThat(WeeklyAvailability.starts(DATE.plusDays(7), ZONE, windows, restrictions.subList(1, 2),
                30, List.of(30, 60), 10)).isEmpty();
    }

    @Test
    @DisplayName("GIVEN an overnight window WHEN starts are generated for both dates THEN each start uses its venue-local date")
    void assignsOvernightStartsToTheirLocalDate() {
        var windows = List.of(
                new WeeklyWindowResult(DayOfWeek.TUESDAY, LocalTime.parse("23:40"), LocalTime.parse("01:10"), 1));

        assertThat(WeeklyAvailability.starts(DATE.minusDays(1), ZONE, windows, List.of(), 30, List.of(20, 50), 10))
                .containsExactly(new WeeklyAvailability.Start(
                        OffsetDateTime.parse("2026-07-14T23:40:00+03:00"), List.of(20, 50)));
        assertThat(WeeklyAvailability.starts(DATE, ZONE, windows, List.of(), 30, List.of(20, 50), 10))
                .containsExactly(
                        new WeeklyAvailability.Start(OffsetDateTime.parse("2026-07-15T00:10:00+03:00"), List.of(20, 50)),
                        new WeeklyAvailability.Start(OffsetDateTime.parse("2026-07-15T00:40:00+03:00"), List.of(20)));
    }

    @Test
    @DisplayName("GIVEN a spring-forward window WHEN starts are generated THEN gap times are omitted and bookings use elapsed minutes")
    void omitsGapStartsAndFitsElapsedDuration() {
        var date = LocalDate.of(2026, 3, 8);
        var zone = ZoneId.of("America/New_York");
        var windows = List.of(window(DayOfWeek.SUNDAY, "01:30", "03:30"));

        assertThat(WeeklyAvailability.starts(date, zone, windows, List.of(), 30, List.of(30, 60), 15))
                .containsExactly(new WeeklyAvailability.Start(
                        OffsetDateTime.parse("2026-03-08T01:30:00-05:00"), List.of(30)));
    }

    @Test
    @DisplayName("GIVEN a fall-back window WHEN starts repeat THEN each offset has the durations that fit before closing")
    void listsRepeatedStartsInInstantOrderWithOffsetSpecificDurations() {
        var date = LocalDate.of(2026, 11, 1);
        var zone = ZoneId.of("America/New_York");
        var windows = List.of(window(DayOfWeek.SUNDAY, "01:00", "02:00"));

        assertThat(WeeklyAvailability.starts(date, zone, windows, List.of(), 30, List.of(30, 60, 90), 0))
                .containsExactly(
                        new WeeklyAvailability.Start(OffsetDateTime.parse("2026-11-01T01:00:00-04:00"), List.of(30, 60, 90)),
                        new WeeklyAvailability.Start(OffsetDateTime.parse("2026-11-01T01:30:00-04:00"), List.of(30, 60, 90)),
                        new WeeklyAvailability.Start(OffsetDateTime.parse("2026-11-01T01:00:00-05:00"), List.of(30, 60)),
                        new WeeklyAvailability.Start(OffsetDateTime.parse("2026-11-01T01:30:00-05:00"), List.of(30)));
    }

    @Test
    @DisplayName("GIVEN split weekly windows WHEN starts are generated THEN no booking crosses the closure")
    void keepsSplitWindowsSeparateInChronologicalOrder() {
        var windows = List.of(
                window(DayOfWeek.WEDNESDAY, "18:00", "19:00"),
                window(DayOfWeek.WEDNESDAY, "16:00", "17:00"));

        assertThat(WeeklyAvailability.starts(DATE, ZONE, windows, List.of(), 30, List.of(30, 90), 0))
                .containsExactly(
                        new WeeklyAvailability.Start(OffsetDateTime.parse("2026-07-15T16:00:00+03:00"), List.of(30)),
                        new WeeklyAvailability.Start(OffsetDateTime.parse("2026-07-15T16:30:00+03:00"), List.of(30)),
                        new WeeklyAvailability.Start(OffsetDateTime.parse("2026-07-15T18:00:00+03:00"), List.of(30)),
                        new WeeklyAvailability.Start(OffsetDateTime.parse("2026-07-15T18:30:00+03:00"), List.of(30)));
    }

    @Test
    @DisplayName("GIVEN overlapping effective windows WHEN starts are generated THEN each start includes all its valid durations once")
    void combinesStartsAndDurationsForOverlappingEffectiveWindows() {
        var windows = List.of(
                window(DayOfWeek.WEDNESDAY, "00:00", "02:00"),
                new WeeklyWindowResult(DayOfWeek.TUESDAY, LocalTime.of(23, 0), LocalTime.of(3, 0), 1));

        assertThat(WeeklyAvailability.starts(DATE, ZONE, windows, windows, 60, List.of(60, 180), 0))
                .containsExactly(
                        new WeeklyAvailability.Start(OffsetDateTime.parse("2026-07-15T00:00:00+03:00"), List.of(60, 180)),
                        new WeeklyAvailability.Start(OffsetDateTime.parse("2026-07-15T01:00:00+03:00"), List.of(60)),
                        new WeeklyAvailability.Start(OffsetDateTime.parse("2026-07-15T02:00:00+03:00"), List.of(60)));
    }

    private WeeklyWindowResult window(DayOfWeek day, String start, String end) {
        return new WeeklyWindowResult(day, LocalTime.parse(start), LocalTime.parse(end), 0);
    }
}
