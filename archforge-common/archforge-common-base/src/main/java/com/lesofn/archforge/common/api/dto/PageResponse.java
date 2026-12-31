package com.lesofn.archforge.common.api.dto;

import java.util.List;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** Shared one-based pagination contract used by business modules and generated APIs. */
@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class PageResponse<T> {

    private final List<T> list;
    private final long total;
    private final int pageSize;
    private final int currentPage;

    public static <T> PageResponse<T> of(List<T> list, long total, int pageSize, int currentPage) {
        return new PageResponse<>(List.copyOf(list), total, pageSize, currentPage);
    }
}
