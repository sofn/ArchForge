package com.lesofn.archforge.meta.table.api.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.Column;
import org.junit.jupiter.api.Test;

class MetaColumnDepartmentAliasTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void acceptsLegacyInputAndSerializesOnlyTheDepartmentName() throws Exception {
        MetaColumn column = mapper.readValue("{\"tenantColumn\":true}", MetaColumn.class);
        assertTrue(column.isDepartmentColumn());
        JsonNode output = mapper.valueToTree(column);
        assertTrue(output.path("departmentColumn").asBoolean());
        assertFalse(output.has("tenantColumn"));
        assertFalse(output.has("departmentColumnRead"));
        assertFalse(output.has("tenantColumnRead"));
        column.setDepartmentColumn(false);
        assertFalse(column.isDepartmentColumn());
    }

    @Test
    void acceptsMatchingNamesAndRejectsConflictsInEitherOrder() throws Exception {
        assertTrue(mapper.readValue("{\"departmentColumn\":true,\"tenantColumn\":true}", MetaColumn.class)
                .isDepartmentColumn());
        assertFalse(mapper.readValue("{\"tenantColumn\":false,\"departmentColumn\":false}", MetaColumn.class)
                .isDepartmentColumn());
        assertThrows(JsonMappingException.class, () -> mapper.readValue(
                "{\"departmentColumn\":true,\"tenantColumn\":false}", MetaColumn.class));
        assertThrows(JsonMappingException.class, () -> mapper.readValue(
                "{\"tenantColumn\":false,\"departmentColumn\":true}", MetaColumn.class));
        assertThrows(JsonMappingException.class, () -> mapper.readValue(
                "{\"departmentColumn\":null,\"tenantColumn\":false}", MetaColumn.class));
    }

    @Test
    void retainsTheExistingDatabaseColumnMapping() throws Exception {
        Column column = MetaColumn.class.getDeclaredField("departmentColumn").getAnnotation(Column.class);
        assertEquals("tenant_column", column.name());
    }
}
