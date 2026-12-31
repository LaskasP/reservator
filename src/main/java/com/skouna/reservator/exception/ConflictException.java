package com.skouna.reservator.exception;

import org.springframework.http.HttpStatus;
import java.util.List;
import java.util.UUID;

public class ConflictException extends ApiException {
    private final List<UUID> conflictingReservationIds;

    public ConflictException(ErrorCode errorCode, String detail) {
        this(errorCode, detail, List.of());
    }

    public ConflictException(ErrorCode errorCode, String detail, List<UUID> conflicts) {
        super(HttpStatus.CONFLICT, errorCode, detail);
        conflictingReservationIds = List.copyOf(conflicts);
    }

    public List<UUID> conflictingReservationIds() {
        return conflictingReservationIds;
    }
}
