package com.lesofn.archforge.server.admin.metatable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.meta.table.api.dto.MetaDataQuery;
import com.lesofn.archforge.meta.table.api.dto.MetaPageResponse;
import com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.meta.table.api.service.MetaTableCrudService;
import com.lesofn.archforge.server.admin.controller.metatable.MetaTableController;
import com.lesofn.archforge.server.admin.dto.request.MetaDataListRequest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletResponse;

/** Unit coverage for data-list request handling: pageSize cap and sort/skip-count passthrough. */
class MetaTableControllerListDataTest {

    private MetaTableCrudService metaTableCrudService;
    private MetaTableController controller;

    @BeforeEach
    void setUp() {
        metaTableCrudService = mock(MetaTableCrudService.class);
        controller = new MetaTableController(metaTableCrudService, new ArchForgeProperties(), mock(
                com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry.class), mock(
                        com.lesofn.archforge.user.api.service.SysUserService.class));
        when(metaTableCrudService.list(any(), any()))
                .thenReturn(MetaPageResponse.of(List.of(), 0, 10, 1));
    }

    @Test
    void exportNeverReflectsARawTableCodeIntoContentDisposition() throws Exception {
        // tableCode is a user-controlled path segment since F3 — the header must stay one well-formed value.
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.export("x\"\r\nX-Injected: 1", "CSV", java.util.Optional.empty(), response);

        String header = String.valueOf(response.getHeader("Content-Disposition"));
        assertFalse(header.contains("\r") || header.contains("\n"), header);
        assertTrue(header.startsWith("attachment;"), header);
    }

    @Test
    @SuppressWarnings("unchecked")
    void exportFiltersJsonIsParsedAndPassedToCrudService() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.export("orders", "CSV", java.util.Optional.of("{\"name\":\"a\"}"), response);

        ArgumentCaptor<java.util.Map<String, Object>> filtersCaptor = ArgumentCaptor.forClass(java.util.Map.class);
        verify(metaTableCrudService).export(eq("orders"),
                eq(com.lesofn.archforge.meta.table.api.enums.MetaDataFormat.CSV), filtersCaptor.capture(), any());
        assertEquals("a", filtersCaptor.getValue().get("name"));
    }

    @Test
    void malformedExportFiltersAreRejectedBeforeWritingResponse() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThrows(MetaTableException.class,
                () -> controller.export("orders", "CSV", java.util.Optional.of("[1,2]"), response));
        org.junit.jupiter.api.Assertions.assertNull(response.getContentType());
    }

    @Test
    void pageSizeAboveCapIsClampedToConfiguredMax() {
        MetaDataListRequest request = new MetaDataListRequest();
        request.setPageSize(100_000);

        controller.listData("orders", request);

        ArgumentCaptor<MetaDataQuery> captor = ArgumentCaptor.forClass(MetaDataQuery.class);
        verify(metaTableCrudService).list(eq("orders"), captor.capture());
        assertEquals(200, captor.getValue().pageSize());
    }

    @Test
    void orderByAndOrderDirAndSkipCountPassThrough() {
        MetaDataListRequest request = new MetaDataListRequest();
        request.setOrderBy("create_time");
        request.setOrderDir("asc");
        request.setSkipCount(true);

        controller.listData("orders", request);

        ArgumentCaptor<MetaDataQuery> captor = ArgumentCaptor.forClass(MetaDataQuery.class);
        verify(metaTableCrudService).list(eq("orders"), captor.capture());
        MetaDataQuery query = captor.getValue();
        assertEquals("create_time", query.orderBy());
        assertEquals("asc", query.orderDir());
        assertTrue(query.skipCount());
    }

    @Test
    void businessErrorFromSortValidationPropagatesAsModuleException() {
        when(metaTableCrudService.list(any(), any()))
                .thenThrow(new MetaTableException(MetaTableErrorCode.META_QUERY_PARAM_INVALID, "排序字段不允许: x"));
        MetaDataListRequest request = new MetaDataListRequest();
        request.setOrderBy("x");

        assertThrows(MetaTableException.class, () -> controller.listData("orders", request));
    }
}
