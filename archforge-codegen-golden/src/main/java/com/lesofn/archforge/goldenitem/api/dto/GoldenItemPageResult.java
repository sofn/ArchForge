package com.lesofn.archforge.goldenitem.api.dto;

import java.util.List;
import lombok.Data;

@Data
@SuppressWarnings("NullAway.Init") // Jackson-populated DTO
public class GoldenItemPageResult<T> {

    private List<T> list;

    private long total;

    private int pageSize;

    private int currentPage;

    public static <T> GoldenItemPageResult<T> of(List<T> list, long total, int pageSize, int currentPage) {
        GoldenItemPageResult<T> result = new GoldenItemPageResult<>();
        result.setList(list);
        result.setTotal(total);
        result.setPageSize(pageSize);
        result.setCurrentPage(currentPage);
        return result;
    }
}
