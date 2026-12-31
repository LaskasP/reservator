package com.skouna.reservator.reservation.idempotency;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.identity.user.IdentityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@SpringBootTest
class IdempotencyServiceTest {

    private static final String ISSUER = "https://identity.example.com";

    private static final Instant NOW = Instant.parse("2026-07-15T12:00:00Z");

    @MockitoBean
    Clock clock;

    @BeforeEach
    void setClock() {
        when(clock.instant()).thenReturn(NOW);
    }

    @Autowired
    IdempotencyService service;

    @Autowired
    IdentityService identities;

    @Autowired
    OrganizationService organizations;

    @Autowired
    TransactionTemplate transactions;

    @Autowired
    JdbcClient jdbc;

    @Test
    @DisplayName("GIVEN an expired result ID pending in the transaction WHEN the same key is reused THEN it returns the new result ID")
    void reusesExpiredPendingResultId() {
        var identity = provisionIdentity();
        var original = UUID.randomUUID();
        var replacement = UUID.randomUUID();

        transactions.executeWithoutResult(transaction -> {
            service.recordResult(identity, "original", original);
            when(clock.instant()).thenReturn(NOW.plusSeconds(86_400));
            assertThat(service.findResult(identity, "replacement")).isEmpty();
            service.recordResult(identity, "replacement", replacement);
            assertThat(service.findResult(identity, "replacement")).contains(replacement);
        });
    }

    @Test
    @DisplayName("GIVEN a completed command WHEN its key and payload are replayed THEN the original immutable result is returned without running the action")
    void replaysOriginalResult() {
        var identity = provisionIdentity();
        var original = new BookingOutcome(UUID.randomUUID(), "HELD", Instant.parse("2026-07-15T12:05:00Z"));

        assertThat(service.execute(identity, "request", BookingOutcome.class, () -> original)).isEqualTo(original);

        var replay = service.execute(identity, "request", BookingOutcome.class, () -> {
            throw new AssertionError("A replay must skip the action");
        });

        assertThat(replay).isEqualTo(original);
    }

    @Test
    @DisplayName("GIVEN a completed hold command WHEN its key reaches the default retention boundary THEN a new command can claim it")
    void allowsKeyReuseAtRetentionBoundary() {
        var identity = provisionIdentity();
        var original = new BookingOutcome(UUID.randomUUID(), "HELD", NOW.plusSeconds(5));
        var replacement = new BookingOutcome(UUID.randomUUID(), "HELD", NOW.plusSeconds(86_405));

        service.execute(identity, "request", BookingOutcome.class, () -> original);

        when(clock.instant()).thenReturn(NOW.plusSeconds(86_399));
        assertThat(service.execute(identity, "request", BookingOutcome.class, () -> replacement))
                .isEqualTo(original);

        when(clock.instant()).thenReturn(NOW.plusSeconds(86_400));
        transactions.executeWithoutResult(transaction -> {
            assertThat(service.execute(identity, "replacement", BookingOutcome.class, () -> replacement))
                    .isEqualTo(replacement);
            assertThat(service.execute(identity, "replacement", BookingOutcome.class, () -> original))
                    .isEqualTo(replacement);
        });
        assertThat(service.execute(identity, "replacement", BookingOutcome.class, () -> original))
                .isEqualTo(replacement);
    }

    @Test
    @DisplayName("GIVEN a used key WHEN its actor, organization, or operation changes THEN each scope can store an independent result")
    void scopesRetriesIndependently() {
        var original = provisionIdentity();
        var other = provisionIdentity();
        var actorScope = new IdempotencyService.CommandIdentity(
                other.actorUserId(), original.organizationId(), original.operation(), original.idempotencyKey());
        var organizationScope = new IdempotencyService.CommandIdentity(
                original.actorUserId(), other.organizationId(), original.operation(), original.idempotencyKey());
        var operationScope = new IdempotencyService.CommandIdentity(
                original.actorUserId(), original.organizationId(), "COMPLETE_HOLD", original.idempotencyKey());
        var fingerprint = IdempotencyService.fingerprint("original");
        var originalResult = UUID.randomUUID();
        service.recordResult(original, fingerprint, originalResult);

        for (var scope : java.util.List.of(actorScope, organizationScope, operationScope)) {
            var result = UUID.randomUUID();
            service.recordResult(scope, fingerprint, result);
            assertThat(service.findResult(scope, fingerprint)).contains(result);
        }
        assertThat(service.findResult(original, fingerprint)).contains(originalResult);
    }

    @Test
    @DisplayName("GIVEN records at and within the retention window WHEN cleanup runs THEN it deletes expired records and preserves fresh results")
    void cleansUpOnlyExpiredRecords() {
        var expired = provisionIdentity();
        var fresh = provisionIdentity();
        var freshResult = UUID.randomUUID();
        service.recordResult(expired, "expired", UUID.randomUUID());
        when(clock.instant()).thenReturn(NOW.plusSeconds(1));
        service.recordResult(fresh, "fresh", freshResult);

        when(clock.instant()).thenReturn(NOW.plusSeconds(86_400));
        service.cleanup();

        assertThat(jdbc.sql("""
                select count(*) from idempotency_record where organization_id = ? and idempotency_key = ?
                """).params(expired.organizationId(), expired.idempotencyKey()).query(Integer.class).single())
                .isZero();
        assertThat(service.findResult(fresh, "fresh")).contains(freshResult);
    }

    private IdempotencyService.CommandIdentity provisionIdentity() {
        var actorId = identities.resolve(new IdentityService.ResolveOidcIdentityCommand(
                ISSUER, "00u-idempotency-" + UUID.randomUUID())).userId();
        var organizationId = organizations.provision(new OrganizationService.ProvisionOrganizationCommand(
                "Idempotency Sports Club", actorId)).organizationId();
        return new IdempotencyService.CommandIdentity(actorId, organizationId, "PLACE_HOLD", UUID.randomUUID());
    }

    record BookingOutcome(UUID reservationId, String status, Instant expiresAt) {
    }
}


