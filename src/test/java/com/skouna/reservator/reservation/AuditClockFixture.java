package com.skouna.reservator.reservation;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Instant;
import java.time.InstantSource;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

@TestConfiguration(proxyBeanMethods = false)
public class AuditClockFixture {

    @Bean
    @Primary
    Clock auditTestClock() {
        var next = new AtomicReference<>(Instant.parse("2026-07-15T12:00:00Z"));
        InstantSource ticks = () -> next.getAndUpdate(instant -> instant.plusMillis(1));
        return ticks.withZone(ZoneOffset.UTC);
    }
}

