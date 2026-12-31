package com.skouna.reservator.reservation.schedule;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.MapKeyJdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "schedule_override")
class ScheduleOverrideEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "resource_id", nullable = false)
    private UUID resourceId;

    @Column(name = "sport_id")
    private UUID sportId;

    @Column(name = "local_date", nullable = false)
    private LocalDate localDate;

    @ElementCollection
    @CollectionTable(name = "schedule_override_window", joinColumns = @JoinColumn(name = "schedule_override_id"))
    // Bind LocalTime directly so PostgreSQL keeps fractional seconds beyond java.sql.Time precision.
    @MapKeyJdbcTypeCode(SqlTypes.LOCAL_TIME)
    @MapKeyColumn(name = "start_time", nullable = false)
    private Map<LocalTime, ClosingTime> windows = new HashMap<>();

    protected ScheduleOverrideEntity() {
    }

    ScheduleOverrideEntity(UUID organizationId, UUID resourceId, UUID sportId, LocalDate localDate) {
        this.organizationId = organizationId;
        this.resourceId = resourceId;
        this.sportId = sportId;
        this.localDate = localDate;
    }

    UUID id() {
        return id;
    }

    UUID sportId() {
        return sportId;
    }

    LocalDate localDate() {
        return localDate;
    }

    List<ScheduleOverrideService.Window> windows() {
        return windows.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> new ScheduleOverrideService.Window(
                        entry.getKey(), entry.getValue().endTime(), entry.getValue().endDayOffset()))
                .toList();
    }

    void replaceWindows(List<ScheduleOverrideService.Window> replacement) {
        // The opening time is part of the window's primary key. Retaining that key lets JPA update its closing time in place.
        var updated = new HashMap<LocalTime, ClosingTime>();
        for (var window : replacement) {
            updated.put(window.startTime(), new ClosingTime(organizationId, window.endTime(), window.endDayOffset()));
        }
        windows.keySet().retainAll(updated.keySet());
        windows.putAll(updated);
    }

    @Embeddable
    record ClosingTime(
            @Column(name = "organization_id", nullable = false) UUID organizationId,
            @JdbcTypeCode(SqlTypes.LOCAL_TIME) @Column(name = "end_time", nullable = false) LocalTime endTime,
            @Column(name = "end_day_offset", nullable = false) int endDayOffset) {
    }
}
