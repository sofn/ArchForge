package com.lesofn.archforge.server.admin.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class MetaTableResponseTest {

    @Test
    void runtimeProjectionKeepsCodesAndPreservesTheOriginalPinnedDefinition() {
        MetaTable table = new MetaTable();
        table.setId(42L);
        table.setTableCode("inventory");
        MetaColumn column = new MetaColumn();
        column.setId(66L);
        column.setTableId(42L);
        column.setColumnCode("name");
        column.setColumnName("Name");
        column.setDataType(MetaColumnType.STRING);

        MetaTableResponse runtime = MetaTableResponse.runtimeOf(table, List.of(column));
        MetaColumn view = Objects.requireNonNull(runtime.getColumns()).getFirst();

        assertEquals("inventory", runtime.getTableCode());
        assertNull(runtime.getId());
        assertEquals("name", view.getColumnCode());
        assertNull(view.getId());
        assertNull(view.getTableId());
        assertNotSame(column, view);
        assertEquals(Long.valueOf(42L), table.getId());
        assertEquals(Long.valueOf(66L), column.getId());
        assertEquals(Long.valueOf(42L), column.getTableId());
        assertEquals(Long.valueOf(42L), MetaTableResponse.of(table).getId());
    }
}
