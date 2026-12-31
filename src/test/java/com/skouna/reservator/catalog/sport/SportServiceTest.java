package com.skouna.reservator.catalog.sport;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class SportServiceTest {

    @Autowired
    SportService sportService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("GIVEN an inactive sport WHEN looking it up by code THEN its inactive snapshot is returned")
    void findsInactiveSportByCode() {
        var sportId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO sport (id, code, display_name, active) VALUES (?, ?, ?, ?)",
                sportId, "football", "Football", false);

        assertThat(sportService.findByCode("football"))
                .contains(new SportService.SportResult(sportId, "football", "Football", false));
    }
}
