package com.cinebook.shared.web;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * Standard paginated API response envelope to keep pagination payloads stable
 * without exposing Spring Data {@link Page} internals directly.
 */
public record PageResponse<T>(
        List<T> items,
        int page,
        int size,
        long totalItems,
        int totalPages,
        boolean hasNext,
        boolean hasPrevious
) {
    public static <T> PageResponse<T> of(Page<?> pageMeta, List<T> items) {
        return new PageResponse<>(
                items,
                pageMeta.getNumber(),
                pageMeta.getSize(),
                pageMeta.getTotalElements(),
                pageMeta.getTotalPages(),
                pageMeta.hasNext(),
                pageMeta.hasPrevious()
        );
    }
}
