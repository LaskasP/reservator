package com.skouna.reservator.reservation.booking;

import com.skouna.reservator.reservation.BookingFixture;
import com.skouna.reservator.reservation.booking.OperationalBookingQueryService.BlockFilters;
import com.skouna.reservator.reservation.booking.OperationalBookingQueryService.PageQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest
@Import(BookingFixture.class)
@Testcontainers(disabledWithoutDocker = true)
class PostgreSqlOperationalBookingReadTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired BookingFixture fixture;
    @Autowired BlockService blockService;
    @Autowired OperationalBookingQueryService queries;
    @MockitoSpyBean JdbcClient jdbc;

    @Test
    @DisplayName("GIVEN a block commits between count and page reads WHEN staff lists blocks THEN both reads use one snapshot")
    void countAndItemsShareOneSnapshot() {
        var club = fixture.club();
        var firstStart = OffsetDateTime.parse("2027-01-11T06:00:00Z");
        createBlock(club, firstStart);
        var filters = new BlockFilters(null, null, null, null);
        var page = new PageQuery(0, 20, "startsAt,asc");
        var committedBetweenReads = new AtomicBoolean();

        try (var writer = Executors.newSingleThreadExecutor()) {
            // Observe the page statement before it executes. The count has already returned.
            doAnswer(invocation -> {
                if (committedBetweenReads.compareAndSet(false, true)) {
                    writer.submit(() -> createBlock(club, firstStart.plusHours(2))).get(10, TimeUnit.SECONDS);
                }
                return invocation.callRealMethod();
            }).when(jdbc).sql(argThat(sql -> sql != null &&
                    sql.matches("(?is).*\\bFROM\\s+booking_block\\b.*\\bORDER\\s+BY\\b.*")));

            var result = queries.blocks(club.organizationId(), club.adminId(), filters, page);
            assertThat(committedBetweenReads).isTrue();
            assertThat(result.totalElements()).isEqualTo(1);
            assertThat(result.items()).extracting(OperationalBlockView::startsAt).containsExactly(firstStart);
        }

        var after = queries.blocks(club.organizationId(), club.adminId(), filters, page);
        assertThat(after.totalElements()).isEqualTo(2);
        assertThat(after.items()).extracting(OperationalBlockView::startsAt)
                .containsExactly(firstStart, firstStart.plusHours(2));
    }

    private void createBlock(BookingFixture.Club club, OffsetDateTime start) {
        blockService.create(club.organizationId(), club.venueId(), null, club.adminId(),
                UUID.randomUUID(), "test", new BlockService.Request(start, start.plusHours(1), "Maintenance"));
    }
}
