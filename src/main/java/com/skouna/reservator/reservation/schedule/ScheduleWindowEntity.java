package com.skouna.reservator.reservation.schedule;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "schedule_window")
class ScheduleWindowEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "schedule_template_id", nullable = false)
    private UUID scheduleTemplateId;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week", nullable = false, length = 16)
    private DayOfWeek dayOfWeek;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "end_day_offset", nullable = false)
    private int endDayOffset;

    protected ScheduleWindowEntity() {
    }

    ScheduleWindowEntity(
            UUID organizationId,
            UUID scheduleTemplateId,
            DayOfWeek dayOfWeek,
            LocalTime startTime,
            LocalTime endTime,
            int endDayOffset) {
        this.organizationId = organizationId;
        this.scheduleTemplateId = scheduleTemplateId;
        this.dayOfWeek = dayOfWeek;
        this.startTime = startTime;
        this.endTime = endTime;
        this.endDayOffset = endDayOffset;
    }

    DayOfWeek getDayOfWeek() {
        return dayOfWeek;
    }

    LocalTime getStartTime() {
        return startTime;
    }

    LocalTime getEndTime() {
        return endTime;
    }

    int getEndDayOffset() {
        return endDayOffset;
    }
}
