package com.skouna.reservator.database;

import com.jayway.jsonpath.JsonPath;
import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.identity.user.IdentityService;
import com.skouna.reservator.reservation.BookingFixture;
import com.skouna.reservator.reservation.audit.AuditService;
import com.skouna.reservator.reservation.booking.BookingCommand;
import com.skouna.reservator.reservation.booking.BlockService;
import com.skouna.reservator.reservation.booking.DirectBooking;
import com.skouna.reservator.reservation.booking.OverrideService;
import com.skouna.reservator.reservation.booking.ReservationLifecycle;
import com.skouna.reservator.reservation.booking.ReservationService;
import com.skouna.reservator.exception.ConflictException;
import com.skouna.reservator.exception.ErrorCode;
import com.skouna.reservator.reservation.resource.ResourceSportConfigurationService;
import org.springframework.context.annotation.Import;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(BookingFixture.class)
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class PostgreSqlMigrationTest {

    private static final String ISSUER = "https://identity.example.com";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    JdbcClient jdbcClient;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    IdentityService identityService;

    @Autowired
    OrganizationService organizationService;

    @Autowired BookingFixture fixture;
    @Autowired ReservationService bookings;
    @Autowired AuditService audit;
    @Autowired ResourceSportConfigurationService configurations;

    @Test
    @DisplayName("GIVEN two concurrent customers WHEN holding the same resource for different sports THEN exactly one reservation and history entry commit")
    void serializesOverlaps() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var option = option(resource);
        var tennis = UUID.randomUUID();
        var code = "tennis-" + tennis;
        jdbcClient.sql("INSERT INTO sport (id, code, display_name, active) VALUES (?, ?, 'Tennis', true)")
                .params(tennis, code).update();
        configurations.configure(new ResourceSportConfigurationService.ConfigureResourceSportCommand(
                club.organizationId(), club.venueId(), resource, code, club.adminId(), "setup", List.of(60), 30, 15));
        var otherSport = new BookingCommand(resource, tennis, option.startsAt(), option.durationMinutes());
        var first = fixture.user("first");
        var second = fixture.user("second");
        assertThat(race(() -> claim(first, option, UUID.randomUUID()),
                () -> claim(second, otherSport, UUID.randomUUID())))
                .containsExactlyInAnyOrder("HELD", "SLOT_UNAVAILABLE");
        var ids = jdbcClient.sql("SELECT id FROM reservation WHERE organization_id = ? AND resource_id = ?")
                .params(club.organizationId(), resource).query(UUID.class).list();
        assertThat(ids).hasSize(1);
        assertThat(history(ids.getFirst())).containsExactly("HELD");
    }

    @Test
    @DisplayName("GIVEN a customer racing two resources WHEN both starts are free THEN only one hold is granted")
    void serializesCustomerLimit() throws Exception {
        var club = fixture.club();
        var first = option(fixture.resource(club));
        var second = option(fixture.resource(club));
        var customer = fixture.user("customer");
        assertThat(race(() -> claim(customer, first, UUID.randomUUID()),
                () -> claim(customer, second, UUID.randomUUID())))
                .containsExactlyInAnyOrder("HELD", "HOLD_LIMIT_EXCEEDED");
    }

    @Test
    @DisplayName("GIVEN concurrent retries WHEN two transactions claim one hold key THEN both receive the same reservation")
    void replaysConcurrentHolds() throws Exception {
        var option = option(fixture.resource(fixture.club()));
        var actor = fixture.user("retry");
        var key = UUID.randomUUID();
        var results = race(() -> bookings.hold(actor, key, null, option).id(),
                () -> bookings.hold(actor, key, null, option).id());
        assertThat(results).hasSize(2).containsOnly(results.getFirst());
        assertThat(history(results.getFirst())).containsExactly("HELD");
    }

    private BookingCommand option(UUID resourceId) {
        return new BookingCommand(resourceId, UUID.fromString("00000000-0000-0000-0000-000000000001"),
                java.time.OffsetDateTime.parse("2027-01-11T08:00:00+02:00"), 60);
    }

    private String claim(UUID actor, BookingCommand option, UUID key) {
        try {
            return bookings.hold(actor, key, null, option).status();
        } catch (ConflictException conflict) {
            return conflict.getErrorCode().name();
        }
    }

    private <T> java.util.List<T> race(java.util.concurrent.Callable<T> first,
                                       java.util.concurrent.Callable<T> second) throws Exception {
        var barrier = new java.util.concurrent.CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> {
                barrier.await();
                return first.call();
            });
            var two = pool.submit(() -> {
                barrier.await();
                return second.call();
            });
            return java.util.List.of(one.get(15, java.util.concurrent.TimeUnit.SECONDS),
                    two.get(15, java.util.concurrent.TimeUnit.SECONDS));
        }
    }

    @Test
    @DisplayName("GIVEN an empty PostgreSQL database WHEN Liquibase runs THEN organization-scoped slice tables and constraints exist")
    void appliesSliceMigrationsToPostgreSql() {
        var tables = Set.copyOf(jdbcClient.sql("""
                        SELECT table_name
                        FROM information_schema.tables
                        WHERE table_schema = 'public'
                        """)
                .query(String.class)
                .list());

        assertThat(tables).contains(
                "user_account",
                "oidc_identity",
                "reservator_organization",
                "organization_membership",
                "venue",
                "bookable_resource",
                "sport",
                "organization_booking_policy",
                "schedule_template",
                "schedule_window",
                "resource_schedule_assignment",
                "resource_sport_configuration",
                "resource_sport_duration",
                "reservation", "reservation_transition", "hold_guard", "booking_block",
                "schedule_override", "schedule_override_window",
                "idempotency_record",
                "audit_entry");

        var venueConstraints = Set.copyOf(jdbcClient.sql("""
                        SELECT constraint_name
                        FROM information_schema.table_constraints
                        WHERE table_schema = 'public'
                          AND table_name = 'venue'
                        """)
                .query(String.class)
                .list());
        assertThat(venueConstraints).contains("uk_venue_id_organization");

        assertThat(constraintsFor("bookable_resource")).contains(
                "uk_bookable_resource_id_organization",
                "fk_bookable_resource_venue_organization");
        assertThat(constraintsFor("resource_schedule_assignment")).contains(
                "fk_resource_schedule_assignment_resource_organization",
                "fk_resource_schedule_assignment_template_organization");
        assertThat(constraintsFor("resource_sport_configuration")).contains(
                "uk_resource_sport_configuration_scope",
                "fk_resource_sport_configuration_template_organization",
                "fk_resource_sport_configuration_resource_organization");
        assertThat(jdbcClient.sql("""
                        SELECT active FROM reservator_organization
                        WHERE id = ?
                        """).param(insertOrganizationWithoutActivity()).query(Boolean.class).single())
                .isTrue();
        assertThat(constraintsFor("resource_sport_duration")).contains(
                "fk_resource_sport_duration_configuration_organization");

        var sportCodes = Set.copyOf(jdbcClient.sql("SELECT code FROM sport")
                .query(String.class)
                .list());
        assertThat(sportCodes).contains("padel");
    }

    private UUID insertOrganizationWithoutActivity() {
        var id = UUID.randomUUID();
        jdbcClient.sql("INSERT INTO reservator_organization(id, name) VALUES (?, ?)")
                .params(id, "Existing club").update();
        return id;
    }

    @Test
    @DisplayName("GIVEN concurrent identical venue commands WHEN PostgreSQL serializes the organization THEN every request returns the same venue")
    void convergesConcurrentVenueCommandsOnPostgreSql() throws Exception {
        var subject = "00u-postgres-concurrent-" + UUID.randomUUID();
        var userId = identityService.resolve(
                new IdentityService.ResolveOidcIdentityCommand(
                        ISSUER,
                        subject)).userId();
        var organizationId = organizationService.provision(
                new OrganizationService.ProvisionOrganizationCommand(
                        "PostgreSQL Sports Club",
                        userId)).organizationId();
        var idempotencyKey = UUID.randomUUID();
        var requestCount = 8;
        var start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(requestCount)) {
            var requests = IntStream.range(0, requestCount)
                    .mapToObj(index -> executor.submit(() -> {
                        start.await();
                        return mockMvc.perform(post(
                                                "/api/v1/organizations/{organizationId}/venues",
                                                organizationId)
                                        .with(jwt().jwt(token -> token
                                                .issuer(ISSUER)
                                                .subject(subject)))
                                        .header("Idempotency-Key", idempotencyKey)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(validVenueRequest()))
                                .andExpect(status().isCreated())
                                .andReturn()
                                .getResponse()
                                .getContentAsString();
                    }))
                    .toList();

            start.countDown();

            var venueIds = new HashSet<String>();
            for (var request : requests) {
                venueIds.add(JsonPath.read(request.get(), "$.id").toString());
            }
            assertThat(venueIds).hasSize(1);
        }
    }

    private String validVenueRequest() {
        return """
                {
                  "name": "Athens Central",
                  "address": {
                    "line1": "1 Ermou Street",
                    "line2": null,
                    "city": "Athens",
                    "region": "Attica",
                    "postalCode": "10563",
                    "countryCode": "GR"
                  },
                  "latitude": 37.9838,
                  "longitude": 23.7275,
                  "timeZone": "Europe/Athens",
                  "active": false
                }
                """;
    }

    private Set<String> constraintsFor(String tableName) {
        return Set.copyOf(jdbcClient.sql("""
                        SELECT constraint_name
                        FROM information_schema.table_constraints
                        WHERE table_schema = 'public'
                          AND table_name = :tableName
                        """)
                .param("tableName", tableName)
                .query(String.class)
                .list());
    }

    @Autowired BlockService blocks;
    @Autowired OverrideService overrides;
    @Autowired ReservationLifecycle lifecycle;
    @Autowired org.springframework.transaction.support.TransactionTemplate transactions;
    @Autowired com.skouna.reservator.catalog.resource.BookableResourceService resources;

    @Test
    @DisplayName("GIVEN a direct booking writes its outcome WHEN the transaction fails THEN state history audit and retry outcome roll back together")
    void rollsBackReservationHistoryAuditAndRetry() {
        var club = fixture.club();
        var option = option(fixture.resource(club));
        var key = UUID.randomUUID();
        var request = new DirectBooking("GUEST", "guest-rollback", option);
        var attempted = new AtomicReference<UUID>();

        assertThatThrownBy(() -> transactions.executeWithoutResult(tx -> {
            var result = bookings.direct(club.organizationId(), club.adminId(), key, "rollback", request);
            attempted.set(result.id());
            assertThat(history(result.id())).containsExactly("CONFIRMED");
            assertThat(audit.findLatest(club.organizationId(), "RESERVATION", result.id()))
                    .hasValueSatisfying(entry -> assertThat(entry.action()).isEqualTo("DIRECT_BOOKING"));
            assertThat(jdbcClient.sql("SELECT result_payload FROM idempotency_record WHERE idempotency_key = ?")
                    .param(key).query(String.class).single()).contains(result.id().toString());
            throw new IllegalStateException("trigger transaction rollback");
        })).isInstanceOf(IllegalStateException.class).hasMessage("trigger transaction rollback");

        assertThat(jdbcClient.sql("SELECT id FROM reservation WHERE id = ?").param(attempted.get())
                .query(UUID.class).optional()).isEmpty();
        assertThat(history(attempted.get())).isEmpty();
        assertThat(audit.findLatest(club.organizationId(), "RESERVATION", attempted.get())).isEmpty();
        assertThat(jdbcClient.sql("SELECT id FROM idempotency_record WHERE idempotency_key = ?")
                .param(key).query(UUID.class).optional()).isEmpty();

        var retried = bookings.direct(club.organizationId(), club.adminId(), key, "retry", request);
        assertThat(retried.id()).isNotEqualTo(attempted.get());
        assertThat(retried.reservedForType()).isEqualTo("GUEST");
        assertThat(retried.reservedForId()).isEqualTo("guest-rollback");
        assertThat(history(retried.id())).containsExactly("CONFIRMED");
        assertThat(bookings.direct(club.organizationId(), club.adminId(), key, "replay", request)).isEqualTo(retried);
    }

    @Test
    @DisplayName("GIVEN a completion holds the resource lock WHEN another completion waits THEN it sees the committed confirmation and adds no history")
    void waitingCompletionReadsCommittedState() throws Exception {
        var club = fixture.club();
        var actor = fixture.user("waiting-customer");
        var reservation = bookings.hold(actor, UUID.randomUUID(), null, option(fixture.resource(club)));
        var waitingPid = new CompletableFuture<Integer>();
        try (var executor = Executors.newSingleThreadExecutor()) {
            var waiting = transactions.execute(tx -> {
                assertThat(lifecycle.complete(actor, reservation.id(), UUID.randomUUID(), null).status())
                        .isEqualTo("CONFIRMED");
                var completion = executor.submit(() -> transactions.execute(waiter -> {
                    waitingPid.complete(jdbcClient.sql("SELECT pg_backend_pid()").query(Integer.class).single());
                    return lifecycle.complete(actor, reservation.id(), UUID.randomUUID(), null);
                }));
                assertThat(waitingOnLock(waitingPid.orTimeout(10, TimeUnit.SECONDS).join())).isTrue();
                return completion;
            });
            assertThatThrownBy(() -> waiting.get(10, TimeUnit.SECONDS)).cause()
                    .isInstanceOfSatisfying(ConflictException.class,
                            failure -> assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.INVALID_RESERVATION_STATE));
        }
        assertThat(history(reservation.id())).containsExactlyInAnyOrder("HELD", "CONFIRMED");
    }

    private List<String> history(UUID reservationId) {
        return jdbcClient.sql("SELECT to_status FROM reservation_transition WHERE reservation_id = ?")
                .param(reservationId).query(String.class).list();
    }

    private boolean waitingOnLock(int pid) {
        var deadline = System.nanoTime() + java.time.Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            if (jdbcClient.sql("SELECT cardinality(pg_blocking_pids(?)) > 0").param(pid).query(Boolean.class).single()) {
                return true;
            }
            java.util.concurrent.locks.LockSupport.parkNanos(25_000_000);
        }
        return false;
    }

    @Test
    @DisplayName("GIVEN a hold at expiry WHEN cleanup races completion THEN only the expiry transition is appended")
    void racesExpiry() throws Exception {
        var club = fixture.club();
        var actor = fixture.user("late");
        var hold = bookings.hold(actor, UUID.randomUUID(), null, option(fixture.resource(club)));
        fixture.advance(10);
        try {
            assertThat(race(() -> {
                lifecycle.expire(club.organizationId(), hold.id());
                return "DONE";
            }, () -> {
                try {
                    return lifecycle.complete(actor, hold.id(), UUID.randomUUID(), null).status();
                } catch (ConflictException failure) {
                    return failure.getErrorCode().name();
                }
            })).containsExactlyInAnyOrder("DONE", "HOLD_EXPIRED");
            assertThat(jdbcClient.sql("SELECT to_status FROM reservation_transition WHERE reservation_id = ?")
                    .param(hold.id()).query(String.class).list()).containsExactlyInAnyOrder("HELD", "EXPIRED");
        } finally {
            fixture.advance(-10);
        }
    }

    private String close(BookingFixture.Club club) {
        var start = java.time.OffsetDateTime.parse("2027-01-11T08:00:00+02:00");
        try {
            blocks.create(club.organizationId(), club.venueId(), null, club.adminId(), UUID.randomUUID(),
                    null, new BlockService.Request(start, start.plusHours(1), "Maintenance"));
            return "BLOCKED";
        } catch (ConflictException failure) {
            return failure.getErrorCode().name();
        }
    }

    @Test
    @DisplayName("GIVEN an open venue WHEN a venue block races a hold THEN only one can claim the interval")
    void racesVenueBlock() throws Exception {
        var club = fixture.club();
        var option = option(fixture.resource(club));
        var customer = fixture.user("contender");
        var results = race(() -> claim(customer, option, UUID.randomUUID()), () -> close(club));
        assertThat(results).isIn(java.util.List.of("HELD", "RESOURCE_BLOCK_CONFLICT"),
                java.util.List.of("SLOT_UNAVAILABLE", "BLOCKED"));
    }

    @Test
    @DisplayName("GIVEN a venue WHEN a block races resource creation THEN the new resource honors the closure")
    void racesCreation() throws Exception {
        var club = fixture.club();
        var results = race(() -> fixture.resource(club).toString(), () -> close(club));
        assertThat(results.getLast()).isEqualTo("BLOCKED");
        assertThat(claim(fixture.user("later"), option(UUID.fromString(results.getFirst())), UUID.randomUUID()))
                .isEqualTo("SLOT_UNAVAILABLE");
    }

    @Test
    @DisplayName("GIVEN a reservation on a deactivated resource WHEN an admin closes the venue THEN it still conflicts")
    void includesInactiveResources() {
        var club = fixture.club();
        var resource = fixture.resource(club);
        bookings.hold(fixture.user("inactive"), UUID.randomUUID(), null, option(resource));
        jdbcClient.sql("UPDATE bookable_resource SET active = false WHERE id = ?").param(resource).update();
        assertThat(close(club)).isEqualTo("RESOURCE_BLOCK_CONFLICT");
    }

    @Test
    @DisplayName("GIVEN a locked resource WHEN a customer books another resource THEN the hold completes before the first lock releases")
    void unrelatedResources() {
        var club = fixture.club();
        var locked = fixture.resource(club);
        var other = option(fixture.resource(club));
        var customer = fixture.user("independent");
        try (var pool = Executors.newSingleThreadExecutor()) {
            transactions.executeWithoutResult(tx -> {
                resources.lock(club.organizationId(), club.venueId(), locked);
                var result = pool.submit(() -> claim(customer, other, UUID.randomUUID()));
                assertThat(result).succeedsWithin(java.time.Duration.ofSeconds(10)).isEqualTo("HELD");
            });
        }
    }

    @Test
    @DisplayName("GIVEN recurring hours WHEN a dated closure races a hold THEN either the hold fails or its ID appears in the warning")
    void racesOverride() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var actor = fixture.user("warning");
        var option = option(resource);
        var results = race(() -> {
            try {
                return bookings.hold(actor, UUID.randomUUID(), null, option).id().toString();
            } catch (com.skouna.reservator.exception.UnprocessableEntityException closed) {
                assertThat(closed.getErrorCode().name()).isEqualTo("START_NOT_ALIGNED");
                return "closed";
            }
        }, () -> {
            var impact = overrides.replace(club.organizationId(), club.venueId(), resource, null,
                    option.startsAt().toLocalDate(), new OverrideService.Replacement(java.util.List.of()),
                    false, club.adminId(), null);
            return impact.impactedReservationIds().isEmpty() ? "closed" : impact.impactedReservationIds().getFirst().toString();
        });
        assertThat(results.getFirst()).isEqualTo(results.getLast());
    }

    @Test
    @DisplayName("GIVEN a free start WHEN direct booking races a customer THEN exactly one transaction takes the resource")
    void racesDirectBooking() throws Exception {
        var club = fixture.club();
        var option = option(fixture.resource(club));
        var actor = fixture.user("walk-in");
        var results = race(() -> claim(actor, option, UUID.randomUUID()), () -> {
            try {
                return bookings.direct(club.organizationId(), club.adminId(), UUID.randomUUID(), null,
                        new DirectBooking("GUEST", "walk-in", option)).status();
            } catch (ConflictException failure) {
                return failure.getErrorCode().name();
            }
        });
        assertThat(results).isIn(java.util.List.of("HELD", "SLOT_UNAVAILABLE"),
                java.util.List.of("SLOT_UNAVAILABLE", "CONFIRMED"));
    }

    @Test
    @DisplayName("GIVEN a new customer WHEN their first HTTP hold arrives twice THEN both requests resolve the same user and return one hold")
    void replaysOnFirstLogin() throws Exception {
        var club = fixture.club();
        var option = option(fixture.resource(club));
        var subject = "first-login-" + UUID.randomUUID();
        var key = UUID.randomUUID();
        java.util.concurrent.Callable<String> submit = () -> {
            var response = mockMvc.perform(post("/api/v1/reservations/holds")
                            .with(BookingFixture.as(subject)).header("Idempotency-Key", key)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"resourceId":"%s","sportId":"%s","startsAt":"%s","durationMinutes":60}
                                    """.formatted(option.resourceId(), option.sportId(), option.startsAt())))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
            return JsonPath.read(response, "$.id");
        };
        var results = race(submit, submit);
        assertThat(results.getFirst()).isEqualTo(results.getLast());
    }

    @Test
    @DisplayName("GIVEN a legacy resource activation WHEN the venue is later deactivated THEN replay preserves the original eligibility")
    void activationReplayAfterUpgrade() throws Exception {
        var club = fixture.club();
        var resource = fixture.resource(club);
        var key = jdbcClient.sql("""
                UPDATE idempotency_record SET result_id = ?, result_payload = NULL
                WHERE organization_id = ? AND operation = 'ACTIVATE_BOOKABLE_RESOURCE'
                RETURNING idempotency_key
                """).params(resource, club.organizationId()).query(UUID.class).single();

        var migration = new org.springframework.core.io.ClassPathResource("db/changelog/016-preserve-activation-results.sql");
        jdbcClient.sql(migration.getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).update();
        jdbcClient.sql("UPDATE venue SET active = false WHERE id = ?").param(club.venueId()).update();
        mockMvc.perform(post("/api/v1/organizations/{org}/venues/{venue}/resources/{resource}/activate",
                        club.organizationId(), club.venueId(), resource)
                        .with(BookingFixture.as(club.subject())).header("Idempotency-Key", key))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.eligibleForAvailability").value(true));
    }

    @Test
    @DisplayName("GIVEN one customer in two organizations WHEN they hold both starts concurrently THEN each organization accepts its hold")
    void independentOrganizations() throws Exception {
        var actor = fixture.user("two-clubs");
        var first = option(fixture.resource(fixture.club()));
        var second = option(fixture.resource(fixture.club()));
        var key = UUID.randomUUID();
        assertThat(race(() -> claim(actor, first, key), () -> claim(actor, second, key)))
                .containsExactly("HELD", "HELD");
    }

    @Test
    @DisplayName("GIVEN a rejected hold WHEN the conflict expires and the same key is retried THEN the rolled back claim is reusable")
    void retriesRolledBackClaim() {
        var option = option(fixture.resource(fixture.club()));
        var owner = fixture.user("previous");
        var actor = fixture.user("retry-claim");
        var key = UUID.randomUUID();
        var originalKey = UUID.randomUUID();
        var original = bookings.hold(owner, originalKey, null, option);
        assertThat(claim(actor, option, key)).isEqualTo("SLOT_UNAVAILABLE");
        fixture.advance(10);
        try {
            assertThat(claim(actor, option, key)).isEqualTo("HELD");
            assertThat(bookings.hold(owner, originalKey, null, option)).isEqualTo(original);
            assertThat(lifecycle.get(owner, original.id()).status()).isEqualTo("EXPIRED");
        } finally {
            fixture.advance(-10);
        }
    }
}
