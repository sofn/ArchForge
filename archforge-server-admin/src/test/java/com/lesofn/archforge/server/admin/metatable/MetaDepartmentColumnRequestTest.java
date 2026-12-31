package com.lesofn.archforge.server.admin.metatable;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.server.admin.dto.request.MetaTableCreateRequest.MetaColumnRequest;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class MetaDepartmentColumnRequestTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void acceptsLegacyJsonAndMapsItToTheCanonicalColumnWithoutLegacyOutput() {
        MetaColumnRequest request = mapper.readValue(body("\"tenantColumn\":true"), MetaColumnRequest.class);
        assertTrue(request.toColumn().isDepartmentColumn());
        JsonNode output = mapper.readTree(mapper.writeValueAsString(request));
        assertTrue(output.path("departmentColumn").asBoolean());
        assertFalse(output.has("tenantColumn"));
        assertFalse(output.has("tenantColumnRead"));
        assertFalse(output.has("departmentColumnRead"));
    }

    @Test
    void acceptsMatchingAliasesAndRejectsConflictingAliasesInEitherOrder() {
        assertTrue(mapper.readValue(body("\"departmentColumn\":true,\"tenantColumn\":true"), MetaColumnRequest.class)
                .toColumn().isDepartmentColumn());
        assertFalse(mapper.readValue(body("\"tenantColumn\":false,\"departmentColumn\":false"), MetaColumnRequest.class)
                .toColumn().isDepartmentColumn());
        RuntimeException first = assertThrows(RuntimeException.class, () -> mapper.readValue(
                body("\"departmentColumn\":true,\"tenantColumn\":false"), MetaColumnRequest.class));
        assertTrue(Objects.requireNonNull(first.getMessage()).contains("conflicts"));
        RuntimeException second = assertThrows(RuntimeException.class, () -> mapper.readValue(
                body("\"tenantColumn\":false,\"departmentColumn\":true"), MetaColumnRequest.class));
        assertTrue(Objects.requireNonNull(second.getMessage()).contains("conflicts"));
    }

    private static String body(String aliases) {
        return "{\"columnCode\":\"dept_id\",\"columnName\":\"Department\",\"dataType\":\"INTEGER\"," + aliases + "}";
    }
}
