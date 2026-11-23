package com.startmywedding.common.response;

import java.util.List;

import org.springframework.data.domain.Page;

/**
 * Paged list format. page is zero-based, like Spring Data.
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean last) {

    // Map entities to DTOs first: PageResponse.from(page.map(mapper::toResponse)).
    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isLast());
    }
}
