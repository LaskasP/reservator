package com.skouna.reservator.reservation.idempotency;

import com.skouna.reservator.exception.ConflictException;
import com.skouna.reservator.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class IdempotencyService {

    private final IdempotencyStore store;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final Duration retention;

    IdempotencyService(
            IdempotencyStore store,
            ObjectMapper objectMapper,
            Clock clock,
            @Value("${reservator.idempotency.retention:24h}") Duration retention) {
        if (retention.isNegative() || retention.isZero()) {
            throw new IllegalArgumentException("Idempotency retention must be positive");
        }
        this.retention = retention;
        this.store = store;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    // Field order and length prefixes must stay compatible with persisted retry keys.
    public static String fingerprint(String... fields) {
        var payload = new StringBuilder();
        for (var field : fields) {
            if (field == null) {
                payload.append("-1:");
            } else {
                payload.append(field.length()).append(':').append(field);
            }
        }
        try {
            var digest = MessageDigest.getInstance("SHA-256")
                    .digest(payload.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Unable to fingerprint command", exception);
        }
    }

    @Transactional
    public <T> T execute(
            CommandIdentity identity, String requestFingerprint, Class<T> resultType, Supplier<T> action) {
        var claimId = UUID.randomUUID();
        var now = clock.instant();
        store.expire(identity, now.minus(retention));
        if (store.claim(claimId, identity, requestFingerprint, now)) {
            var result = action.get();
            store.complete(claimId, identity.organizationId(), objectMapper.writeValueAsString(result));
            return result;
        }
        var storedResult = store.find(identity).orElseThrow();
        requireMatchingFingerprint(storedResult.requestFingerprint(), requestFingerprint);
        return objectMapper.readValue(storedResult.resultPayload(), resultType);
    }

    @Transactional
    public Optional<UUID> findResult(CommandIdentity identity, String requestFingerprint) {
        store.expire(identity, clock.instant().minus(retention));
        return store.find(identity)
                .map(record -> {
                    requireMatchingFingerprint(record.requestFingerprint(), requestFingerprint);
                    return record.resultId();
                });
    }

    private void requireMatchingFingerprint(String originalFingerprint, String requestFingerprint) {
        if (!originalFingerprint.equals(requestFingerprint)) {
            throw new ConflictException(
                    ErrorCode.IDEMPOTENCY_KEY_REUSED,
                    "The idempotency key was already used with a different request.");
        }
    }

    @Transactional
    public void recordResult(
            CommandIdentity identity,
            String requestFingerprint,
            UUID resultId) {
        store.recordResult(identity, requestFingerprint, resultId, clock.instant());
    }

    @Scheduled(initialDelay = 60000, fixedDelay = 3600000)
    @Transactional
    public void cleanup() {
        store.cleanup(clock.instant().minus(retention));
    }

    public record CommandIdentity(
            UUID actorUserId,
            UUID organizationId,
            String operation,
            UUID idempotencyKey) {
    }
}
