package com.nxin.agenticorcha.console.common.page;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Helpers to convert AgenticOrchaConsole 1-based {@link PageRequest} to Spring's 0-based {@link Pageable}.
 */
public final class PageUtils {

    private PageUtils() {
    }

    public static Pageable toSpringPageable(PageRequest req, java.util.Set<String> sortWhitelist) {
        Sort sort = req.toSort(sortWhitelist);
        int zeroBased = Math.max(0, req.page() - 1);
        if (sort.isUnsorted()) {
            return org.springframework.data.domain.PageRequest.of(zeroBased, req.pageSize());
        }
        return org.springframework.data.domain.PageRequest.of(zeroBased, req.pageSize(), sort);
    }
}