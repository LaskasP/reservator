package com.skouna.reservator.reservation.schedule;

import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.exception.UnprocessableEntityException;
import com.skouna.reservator.reservation.BookingFixture;
import com.skouna.reservator.reservation.audit.AuditQueryService;
import com.skouna.reservator.reservation.availability.AvailabilityService;
import com.skouna.reservator.reservation.booking.BookingCommand;
import com.skouna.reservator.reservation.booking.OverrideService;
import com.skouna.reservator.reservation.booking.ReservationLifecycle;
import com.skouna.reservator.reservation.booking.ReservationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(BookingFixture.class)
@Testcontainers(disabledWithoutDocker = true)
class PostgreSqlScheduleOverrideTest {

    private static final UUID PADEL = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final LocalDate DATE = LocalDate.of(2027, 1, 4);

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired private BookingFixture fixture;
    @Autowired private AuditQueryService audit;
    @Autowired private AvailabilityService availability;
    @Autowired private OverrideService overrides;
    @Autowired private ScheduleOverrideService schedules;
    @Autowired private ReservationService bookings;
    @Autowired private ReservationLifecycle lifecycle;

    @Test
    @DisplayName("GIVEN a hold and split hours WHEN an admin previews and applies shorter hours THEN impact sees the replacement and only apply commits it")
    void previewsAndCommitsReplacementOfExistingWindow() {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var customer = fixture.user("shorter-hours");
        var morning = window("08:00", "10:15");
        var evening = window("18:00", "21:00");
        var shortened = window("08:00", "10:00");
        var id = replace(club, resource, null, false, List.of(morning, evening)).id();
        var hold = bookings.hold(customer, UUID.randomUUID(), null, option(resource, "09:00"));

        var preview = replace(club, resource, null, true, List.of(shortened));
        assertThat(preview).isEqualTo(new OverrideService.Impact(null, false, List.of(hold.id())));
        assertThat(schedules.findWindows(club.organizationId(), resource, null, DATE)).containsExactly(morning, evening);

        var applied = replace(club, resource, null, false, List.of(shortened));
        assertThat(applied).isEqualTo(new OverrideService.Impact(id, true, List.of(hold.id())));
        assertThat(schedules.findWindows(club.organizationId(), resource, null, DATE)).containsExactly(shortened);
        assertThat(lifecycle.get(customer, hold.id()).status()).isEqualTo("HELD");
    }

    @Test
    @DisplayName("GIVEN dated sport hours WHEN a closure races a hold THEN either the hold is rejected or the closure reports its ID")
    void serializesSportClosureWithHold() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var customer = fixture.user("sport-closure");
        var open = replace(club, resource, PADEL, false, List.of(window("08:00", "10:15")));
        var start = new CyclicBarrier(2);

        try (var pool = Executors.newFixedThreadPool(2)) {
            var hold = pool.submit(() -> {
                start.await();
                try {
                    return List.of(bookings.hold(customer, UUID.randomUUID(), null, option(resource, "08:00")).id());
                } catch (UnprocessableEntityException closed) {
                    assertThat(closed.getErrorCode()).isEqualTo(ErrorCode.START_NOT_ALIGNED);
                    return List.<UUID>of();
                }
            });
            var closure = pool.submit(() -> {
                start.await();
                return replace(club, resource, PADEL, false, List.of());
            });
            var applied = closure.get(15, TimeUnit.SECONDS);

            assertThat(applied.id()).isEqualTo(open.id());
            assertThat(applied.impactedReservationIds()).isEqualTo(hold.get(15, TimeUnit.SECONDS));
        }
    }

    @Test
    @DisplayName("GIVEN an available start from browse WHEN an admin closes its date THEN a hold rechecks the hours")
    void rejectsHoldAfterBrowsedHoursChange() {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var customer = fixture.user("stale-availability");
        var start = availability.browse(club.venueId(), "padel", DATE, DATE.plusDays(13))
                .resources().getFirst().starts().getFirst().startsAt();

        var closed = replace(club, resource, PADEL, false, List.of());
        var repeated = replace(club, resource, PADEL, false, List.of());

        assertThat(repeated).isEqualTo(closed);
        assertThat(audit.list(new AuditQueryService.AuditQuery(
                club.organizationId(), club.adminId(), null, null, null, "SCHEDULE_OVERRIDE_REPLACED",
                "SCHEDULE_OVERRIDE", closed.id(), 0, 10, "occurredAt,desc")).totalElements()).isEqualTo(1);
        assertThatThrownBy(() -> bookings.hold(customer, UUID.randomUUID(), null, new BookingCommand(resource, PADEL, start, 60)))
                .isInstanceOfSatisfying(UnprocessableEntityException.class,
                        failure -> assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.START_NOT_ALIGNED));
    }

    @Test
    @DisplayName("GIVEN a dated window with fractional seconds WHEN hours are reloaded THEN PostgreSQL preserves both endpoints")
    void preservesSubMillisecondWindowEndpoints() {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var window = window("08:00:00.123456", "10:15:00.234567");

        replace(club, resource, null, false, List.of(window));

        assertThat(schedules.findWindows(club.organizationId(), resource, null, DATE)).containsExactly(window);
    }

    @Test
    @DisplayName("GIVEN fractional window endpoints WHEN an admin reapplies the same hours THEN database precision does not create an audit change")
    void preservesNoOpReplacementAtDatabasePrecision() {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var windows = List.of(window("08:00:00.1234564", "10:15:00.2345674"));

        var original = replace(club, resource, null, false, windows);
        assertThat(replace(club, resource, null, false, windows)).isEqualTo(original);
        assertThat(audit.list(new AuditQueryService.AuditQuery(
                club.organizationId(), club.adminId(), null, null, null, "SCHEDULE_OVERRIDE_REPLACED",
                "SCHEDULE_OVERRIDE", original.id(), 0, 10, "occurredAt,desc")).totalElements()).isEqualTo(1);
    }

    private OverrideService.Impact replace(BookingFixture.Club club, UUID resource, UUID sport, boolean preview,
                                           List<ScheduleOverrideService.Window> windows) {
        return overrides.replace(club.organizationId(), club.venueId(), resource, sport, DATE,
                new OverrideService.Replacement(windows), preview, club.adminId(), null);
    }

    private static ScheduleOverrideService.Window window(String start, String end) {
        return new ScheduleOverrideService.Window(LocalTime.parse(start), LocalTime.parse(end), 0);
    }

    private static BookingCommand option(UUID resource, String time) {
        return new BookingCommand(resource, PADEL, OffsetDateTime.parse(DATE + "T" + time + "+02:00"), 60);
    }
}
