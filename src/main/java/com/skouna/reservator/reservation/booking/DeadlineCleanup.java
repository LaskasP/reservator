package com.skouna.reservator.reservation.booking;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.ZoneOffset;

@Component
@RequiredArgsConstructor
class DeadlineCleanup {
    private final ReservationRepository reservations;
    private final ReservationLifecycle lifecycle;
    private final Clock clock;

    @Scheduled(initialDelay = 60000, fixedDelay = 60000)
    void run() {
        var now = clock.instant().atOffset(ZoneOffset.UTC);
        reservations.overdue(now).forEach(target -> lifecycle.expire(target.organizationId(), target.id()));
    }
}
