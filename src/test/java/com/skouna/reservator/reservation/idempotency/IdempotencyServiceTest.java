package com.skouna.reservator.reservation.idempotency;

import com.skouna.reservator.catalog.organization.OrganizationService;
import com.skouna.reservator.identity.user.IdentityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@org.springframework.boot.test.context.SpringBootTest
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
        assertThat(service.execute(identity, "replacement", BookingOutcome.class, () -> replacement))
                .isEqualTo(replacement);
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


