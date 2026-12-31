package com.lesofn.archforge.common.api.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.lesofn.archforge.common.utils.jackson.JsonUtil;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PageResponseTest {

    @Test
    void keepsThePublicJsonShapeAndSnapshotsTheList() {
        List<String> rows = new ArrayList<>(List.of("first"));
        PageResponse<String> page = PageResponse.of(rows, 12, 5, 2);
        rows.clear();

        assertEquals(List.of("first"), page.getList());
        assertEquals(JsonUtil.getObjectMapper().readTree(
                "{\"list\":[\"first\"],\"total\":12,\"pageSize\":5,\"currentPage\":2}"),
                JsonUtil.getObjectMapper().readTree(JsonUtil.getObjectMapper().writeValueAsString(page)));
    }
}
