package com.skouna.reservator.database;

import com.skouna.reservator.catalog.venue.VenueService;
import com.skouna.reservator.exception.ConflictException;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.reservation.BookingFixture;
import com.skouna.reservator.reservation.booking.BlockService;
import com.skouna.reservator.reservation.venue.VenueCommandService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(BookingFixture.class)
@Testcontainers(disabledWithoutDocker = true)
class PostgreSqlVenueTimeZoneTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    BookingFixture fixture;

    @Autowired
    VenueService venues;

    @Autowired
    VenueCommandService venueCommands;

    @Autowired
    BlockService blocks;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcClient jdbc;

    @Test
    @DisplayName("GIVEN a future resource block being committed WHEN an ADMIN corrects the venue time zone THEN correction waits and rejects the committed activity")
    void correctionWaitsForResourceBlock() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        venueCommands.setActive(new VenueCommandService.SetActiveCommand(
                club.organizationId(), club.venueId(), club.adminId(), "deactivate", false));
        var startsAt = OffsetDateTime.parse("2027-01-11T08:00:00+02:00");
        var block = new BlockService.Request(startsAt, startsAt.plusHours(1), "Maintenance");
        var correction = new VenueCommandService.CorrectTimeZoneCommand(
                club.organizationId(), club.venueId(), club.adminId(), UUID.randomUUID(), "correct", "Europe/Rome");

        var blockInserted = new CountDownLatch(1);
        var allowCommit = new CountDownLatch(1);
        var correctionPid = new CompletableFuture<Integer>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var blockWrite = executor.submit(() -> transactions.executeWithoutResult(transaction -> {
                blocks.create(club.organizationId(), club.venueId(), resource, club.adminId(),
                        UUID.randomUUID(), "future-block", block);
                blockInserted.countDown();
                await(allowCommit);
            }));
            assertThat(blockInserted.await(10, TimeUnit.SECONDS)).isTrue();
            var correctionWrite = executor.submit(() -> transactions.execute(transaction -> {
                correctionPid.complete(jdbc.sql("SELECT pg_backend_pid()").query(Integer.class).single());
                return venueCommands.correctTimeZone(correction);
            }));
            try {
                assertThat(waitsOnPostgresLock(correctionPid.get(10, TimeUnit.SECONDS))).isTrue();
            } finally {
                allowCommit.countDown();
            }
            blockWrite.get(10, TimeUnit.SECONDS);
            assertThatThrownBy(() -> correctionWrite.get(10, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .cause()
                    .isInstanceOfSatisfying(ConflictException.class, failure ->
                            assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.VENUE_TIME_ZONE_CHANGE_BLOCKED));
        }

        assertThat(venues.get(club.organizationId(), club.venueId()).timeZone()).isEqualTo("Europe/Athens");
    }

    private boolean waitsOnPostgresLock(int backendPid) throws InterruptedException {
        var deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            var blocked = jdbc.sql("SELECT cardinality(pg_blocking_pids(:pid)) > 0")
                    .param("pid", backendPid).query(Boolean.class).single();
            if (blocked) {
                return true;
            }
            Thread.sleep(25);
        }
        return false;
    }

    private void await(CountDownLatch latch) {
        try {
            if (!latch.await(20, TimeUnit.SECONDS)) {
                throw new AssertionError("Timed out waiting to commit the resource block");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        }
    }
}
