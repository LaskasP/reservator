package com.skouna.reservator.architecture;

import com.skouna.reservator.reservation.resource.ResourceSportConfigurationService.ConfigureResourceSportCommand;
import com.skouna.reservator.reservation.resource.ResourceSportConfigurationService.ResourceSportConfigurationResult;
import com.skouna.reservator.reservation.schedule.ScheduleTemplateService.CreateScheduleTemplateCommand;
import com.skouna.reservator.reservation.schedule.ScheduleTemplateService.ScheduleTemplateResult;
import com.skouna.reservator.reservation.schedule.ScheduleTemplateService.WeeklyWindowCommand;
import com.skouna.reservator.reservation.schedule.ScheduleTemplateService.WeeklyWindowResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingConfigurationRecordsTest {

    @Test
    @DisplayName("GIVEN schedule records WHEN the caller changes weekly windows THEN the command and result retain immutable snapshots")
    void snapshotsWeeklyWindows() {
        var start = LocalTime.of(8, 0);
        var end = LocalTime.of(22, 0);
        var input = new WeeklyWindowCommand(DayOfWeek.MONDAY, start, end, 0);
        var output = new WeeklyWindowResult(DayOfWeek.MONDAY, start, end, 0);
        var inputs = new ArrayList<>(List.of(input));
        var outputs = new ArrayList<>(List.of(output));
        var command = new CreateScheduleTemplateCommand(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "setup", "Week", inputs);
        var result = new ScheduleTemplateResult(
                UUID.randomUUID(), command.organizationId(), command.name(), outputs);

        inputs.clear();
        outputs.clear();

        assertThat(command.windows()).containsExactly(input);
        assertThat(result.windows()).containsExactly(output);
        assertThatThrownBy(() -> command.windows().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> result.windows().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("GIVEN sport configuration records WHEN the caller changes allowed durations THEN the command and result retain immutable snapshots")
    void snapshotsAllowedDurations() {
        var durations = new ArrayList<>(List.of(60, 90));
        var command = new ConfigureResourceSportCommand(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "padel",
                UUID.randomUUID(), "setup", durations, 30, 0);
        var result = new ResourceSportConfigurationResult(
                UUID.randomUUID(), command.organizationId(), command.resourceId(),
                "padel", durations, 30, 0, true);

        durations.clear();

        assertThat(command.allowedDurationsMinutes()).containsExactly(60, 90);
        assertThat(result.allowedDurationsMinutes()).containsExactly(60, 90);
        assertThatThrownBy(() -> command.allowedDurationsMinutes().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> result.allowedDurationsMinutes().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
