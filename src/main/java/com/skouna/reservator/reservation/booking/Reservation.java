package com.skouna.reservator.reservation.booking;

import java.time.OffsetDateTime;
import java.util.UUID;

record Reservation(
        UUID id, UUID organizationId, UUID venueId, UUID resourceId, UUID sportId,
        String reservedForType, String reservedForId, UUID createdByUserId,
        OffsetDateTime startsAt, OffsetDateTime endsAt, OffsetDateTime blockingEnd,
        String zoneId, String status, String confirmationMode, OffsetDateTime holdExpiresAt,
        OffsetDateTime cancellationDeadline, int approvalTimeoutMinutes,
        OffsetDateTime approvalDeadline, String attendance) {

    ReservationView view() {
        return view(status);
    }

    ReservationView view(String effectiveStatus) {
        return new ReservationView(id, resourceId, sportId, effectiveStatus, startsAt.toInstant(), endsAt.toInstant(),
                confirmationMode, holdExpiresAt == null ? null : holdExpiresAt.toInstant(),
                cancellationDeadline.toInstant(), approvalDeadline == null ? null : approvalDeadline.toInstant(),
                zoneId, attendance);
    }
}
