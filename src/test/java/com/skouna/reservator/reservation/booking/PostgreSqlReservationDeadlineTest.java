package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.exception.ConflictException;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.reservation.BookingFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Import(BookingFixture.class)
@Testcontainers(disabledWithoutDocker = true)
class PostgreSqlReservationDeadlineTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired BookingFixture fixture;
    @Autowired ReservationService reservations;
    @Autowired ReservationLifecycle lifecycle;
    @Autowired TransactionTemplate transactions;
    @Autowired JdbcClient jdbc;
    @MockitoBean DeadlineCleanup scheduledCleanup;

    @Test
    @DisplayName("GIVEN a pending approval at its deadline WHEN cleanup races staff approval THEN only the timeout transition is appended")
    void racesApprovalAtItsDeadline() throws Exception {
        var club = fixture.club();
        fixture.policy(club, "MANUAL_APPROVAL");
        var owner = fixture.user("customer-" + UUID.randomUUID());
        var option = new BookingCommand(fixture.resource(club), UUID.fromString("00000000-0000-0000-0000-000000000001"),
                OffsetDateTime.parse("2027-01-11T08:00:00+02:00"), 60);
        var hold = reservations.hold(owner, UUID.randomUUID(), "test", option);
        var pending = lifecycle.complete(owner, hold.id(), UUID.randomUUID(), "test");
        assertThat(pending.status()).isEqualTo("PENDING_APPROVAL");

        fixture.advance(30);
        try {
            runConcurrentApprovalAndCleanup(club, pending.id());
            assertThat(lifecycle.get(owner, pending.id()).status()).isEqualTo("REJECTED");
            assertThat(jdbc.sql("""
                    SELECT to_status FROM reservation_transition WHERE reservation_id = ?
                    """).param(pending.id()).query(String.class).list())
                    .containsExactlyInAnyOrder("HELD", "PENDING_APPROVAL", "REJECTED");
            assertThat(jdbc.sql("""
                    SELECT reason_code FROM reservation_transition WHERE reservation_id = ? AND to_status = 'REJECTED'
                    """).param(pending.id()).query(String.class).single())
                    .isEqualTo("APPROVAL_TIMEOUT");
        } finally {
            fixture.advance(-30);
        }
    }

    private void runConcurrentApprovalAndCleanup(BookingFixture.Club club, UUID reservationId) throws Exception {
        var cleanupTransitioned = new CountDownLatch(1);
        var allowCleanupCommit = new CountDownLatch(1);
        var approvalPid = new CompletableFuture<Integer>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var cleanup = executor.submit(() -> transactions.executeWithoutResult(transaction -> {
                lifecycle.expire(club.organizationId(), reservationId);
                cleanupTransitioned.countDown();
                await(allowCleanupCommit);
            }));
            try {
                await(cleanupTransitioned);
                var approval = executor.submit(() -> transactions.executeWithoutResult(transaction -> {
                    approvalPid.complete(jdbc.sql("SELECT pg_backend_pid()").query(Integer.class).single());
                    lifecycle.decide(club.organizationId(), club.adminId(), reservationId,
                            UUID.randomUUID(), "test", "CONFIRMED", null);
                }));
                assertThat(waitsOnPostgresLock(approvalPid.get(10, TimeUnit.SECONDS))).isTrue();
                allowCleanupCommit.countDown();
                cleanup.get(10, TimeUnit.SECONDS);
                assertThatThrownBy(() -> approval.get(10, TimeUnit.SECONDS))
                        .cause().isInstanceOfSatisfying(ConflictException.class,
                                failure -> assertThat(failure.getErrorCode())
                                        .isEqualTo(ErrorCode.INVALID_RESERVATION_STATE));
            } finally {
                allowCleanupCommit.countDown();
            }
        }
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

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(20, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        }
    }
}
