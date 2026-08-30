package com.nxin.agenticorcha.console.common.page;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Phase 1 page response wrapper (1-based {@code page}, matches API contract).
 *
 * <p>Translates Spring's 0-based {@link Page} via {@link #of(Page)}.
 */
public record PageResponse<T>(
        List<T> items,
        int page,
        int pageSize,
        long total,
        int totalPages,
        boolean hasNext
) {

    public static <T> PageResponse<T> of(Page<T> p) {
        return new PageResponse<>(
                p.getContent(),
                p.getNumber() + 1,
                p.getSize(),
                p.getTotalElements(),
                p.getTotalPages(),
                p.hasNext()
        );
    }

    public static <T> PageResponse<T> of(List<T> items, long total, int page, int pageSize) {
        int totalPages = pageSize > 0 ? (int) Math.ceil((double) total / pageSize) : 0;
        boolean hasNext = page < totalPages;
        return new PageResponse<>(items, page, pageSize, total, totalPages, hasNext);
    }
}