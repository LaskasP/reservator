package com.skouna.reservator.reservation.schedule;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

interface ScheduleWindowRepository extends JpaRepository<ScheduleWindowEntity, UUID> {

    List<ScheduleWindowEntity> findByOrganizationIdAndScheduleTemplateIdOrderByDayOfWeekAscStartTimeAsc(
            UUID organizationId,
            UUID scheduleTemplateId);
}
