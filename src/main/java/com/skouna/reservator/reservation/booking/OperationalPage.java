package com.skouna.reservator.reservation.booking;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "One zero-based page of organization-scoped operational results.")
record OperationalPage<T>(
        @Schema(description = "Results in the requested order") List<T> items,
        @Schema(description = "Zero-based page number", example = "0") int page,
        @Schema(description = "Maximum number of items on this page", example = "20") int size,
        @Schema(description = "Number of matching results across pages", example = "32") long totalElements,
        @Schema(description = "Number of pages that contain results", example = "2") long totalPages) {

    OperationalPage {
        items = List.copyOf(items);
    }

    static <T> OperationalPage<T> of(List<T> items, int page, int size, long count) {
        return new OperationalPage<>(items, page, size, count, Math.ceilDiv(count, size));
    }
}
