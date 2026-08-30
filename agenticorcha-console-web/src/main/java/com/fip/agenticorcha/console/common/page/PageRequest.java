package com.nxin.agenticorcha.console.common.page;

import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Sort;

import java.util.Set;

/**
 * Phase 1 page request wrapper (1-based).
 *
 * <p>{@code page} defaults to 1 and must be {@code >= 1}.
 * {@code pageSize} defaults to 20 and must be in {@code [1, 100]}.
 * {@code sortBy} must be in the whitelist passed to {@link #toSort(Set)}.
 */
public record PageRequest(
        @Min(1) Integer page,
        @Min(1) @Max(100) Integer pageSize,
        String sortBy,
        String sortOrder
) {

    public PageRequest {
        if (page == null) {
            page = 1;
        }
        if (pageSize == null) {
            pageSize = 20;
        }
    }

    public PageRequest() {
        this(1, 20, null, null);
    }

    public PageRequest(Integer page, Integer pageSize) {
        this(page, pageSize, null, null);
    }

    /**
     * Build a Spring {@link Sort} honoring the configured sort field and order.
     *
     * @param whitelist allowed sort fields; throws {@link BizException} if {@code sortBy} is set
     *                 and not in the whitelist, or if {@code sortOrder} is not {@code asc}/{@code desc}.
     */
    public Sort toSort(Set<String> whitelist) {
        if (sortBy == null || sortBy.isBlank()) {
            return Sort.unsorted();
        }
        if (whitelist == null || !whitelist.contains(sortBy)) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "invalid sortBy: " + sortBy);
        }
        Sort.Direction direction = Sort.Direction.ASC;
        if (sortOrder != null && !sortOrder.isBlank()) {
            String normalized = sortOrder.trim().toLowerCase();
            if (!normalized.equals("asc") && !normalized.equals("desc")) {
                throw new BizException(ErrorCode.VALIDATION_ERROR,
                        "invalid sortOrder: " + sortOrder + " (must be asc or desc)");
            }
            if (normalized.equals("desc")) {
                direction = Sort.Direction.DESC;
            }
        }
        return Sort.by(direction, sortBy);
    }
}