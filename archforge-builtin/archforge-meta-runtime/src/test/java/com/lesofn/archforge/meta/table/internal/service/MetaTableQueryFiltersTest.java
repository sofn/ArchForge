package com.lesofn.archforge.meta.table.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableValidator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MetaTableQueryFiltersTest {

    @Test
    void nonSearchableFiltersRejectBothProvidedAndEmptyValues() {
        MetaColumn column = new MetaColumn();
        column.setColumnCode("name");
        column.setDataType(MetaColumnType.STRING);
        column.setSearchable(false);
        for (String value : List.of("one", "")) {
            MetaTableException error = assertThrows(MetaTableException.class,
                    () -> MetaTableQueryFilters.build(new MetaTableValidator(), List.of(column), Map.of("name", value),
                            "main"));
            assertTrue(error.getErrorInfo().getMsg().contains("name"));
        }
        column.setSearchable(true);
        assertEquals("", MetaTableQueryFilters.build(new MetaTableValidator(), List.of(column), Map.of("name", ""), "main")
                .sql());
    }
}
