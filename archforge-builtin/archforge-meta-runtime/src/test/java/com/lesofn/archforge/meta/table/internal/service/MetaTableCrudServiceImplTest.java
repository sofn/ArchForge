package com.lesofn.archforge.meta.table.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.dto.MetaDataQuery;
import com.lesofn.archforge.meta.table.api.dto.MetaPageResponse;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry.TableSnapshot;
import com.lesofn.archforge.meta.table.internal.datascope.MetaDataScopeFilter;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableValidator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterUtils;

/** Regression tests for SQLi-safe JSON filters, sort whitelist and skip-count semantics. */
class MetaTableCrudServiceImplTest {

    private NamedParameterJdbcTemplate jdbcTemplate;
    private MetaDefinitionRegistry registry;
    private MetaTableCrudServiceImpl service;

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(NamedParameterJdbcTemplate.class);
        registry = mock(MetaDefinitionRegistry.class);
        MetaDataScopeFilter dataScopeFilter = mock(MetaDataScopeFilter.class);
        when(dataScopeFilter.buildClause(any(), anyString(), any(MapSqlParameterSource.class))).thenReturn("");
        service = new MetaTableCrudServiceImpl(jdbcTemplate, registry, mock(
                MetaTableValidator.class), mock(
                        MetaTableDataInserter.class), mock(MetaTableDataExporter.class), mock(
                                MetaTableDataImporter.class), dataScopeFilter);
    }

    @Test
    void singleSegmentJsonFilterEscapesSingleQuotesInKey() {
        stubTableWithJsonColumn();
        when(jdbcTemplate.queryForList(anyString(), any(MapSqlParameterSource.class)))
                .thenReturn(List.of());

        service.list("testtable", MetaDataQuery.of(Map.of("extra.a'b OR 1=1--", "x"), 1, 10));

        assertEquals("a''b OR 1=1--", capturedJsonPathLiteral());
    }

    @Test
    void multiSegmentJsonFilterEscapesSingleQuotesInKey() {
        stubTableWithJsonColumn();
        when(jdbcTemplate.queryForList(anyString(), any(MapSqlParameterSource.class)))
                .thenReturn(List.of());

        service.list("testtable", MetaDataQuery.of(Map.of("extra.a'.b'", "x"), 1, 10));

        String sql = capturedSql();
        int start = sql.indexOf("#>> ARRAY[");
        int end = sql.indexOf("] LIKE :", start);
        String literal = sql.substring(start + "#>> ARRAY[".length(), end);
        assertEquals("'a''', 'b'''", literal);
    }

    /** The key is caller input: it may shape a string literal, never a parameter name (a tab ends the name). */
    @Test
    void filterKeyNeverReachesTheSqlAsAParameterName() {
        stubTableWithJsonColumn();
        when(jdbcTemplate.queryForList(anyString(), any(MapSqlParameterSource.class)))
                .thenReturn(List.of());
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("extra.a", "%");
        filters.put("extra.a\tOR\t1=1\t--", "%");

        service.list("testtable", new MetaDataQuery(filters, 1, 10, null, null, true));

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<MapSqlParameterSource> params = ArgumentCaptor.forClass(MapSqlParameterSource.class);
        verify(jdbcTemplate).queryForList(sql.capture(), params.capture());
        String jdbcSql = NamedParameterUtils.substituteNamedParameters(sql.getValue(), params.getValue());
        String outsideLiterals = jdbcSql.replaceAll("'[^']*'", "''");
        assertFalse(outsideLiterals.contains("1=1"), outsideLiterals);
        for (String name : Objects.requireNonNull(params.getValue().getParameterNames())) {
            assertTrue(name.matches("filter_\\d+|limit|offset"), name);
        }
    }

    @Test
    void knownColumnSortIsWhitelistedAndQuoted() {
        stubTableWithJsonColumn();
        when(jdbcTemplate.queryForList(anyString(), any(MapSqlParameterSource.class)))
                .thenReturn(List.of());

        service.list("testtable", new MetaDataQuery(Map.of(), 1, 10, "extra", "asc", false));

        assertTrue(capturedSql().contains("ORDER BY main.\"extra\" ASC"));
    }

    @Test
    void auditColumnSortIsAllowed() {
        stubTableWithJsonColumn();
        when(jdbcTemplate.queryForList(anyString(), any(MapSqlParameterSource.class)))
                .thenReturn(List.of());

        service.list("testtable", new MetaDataQuery(Map.of(), 1, 10, "create_time", null, false));

        assertTrue(capturedSql().contains("ORDER BY main.\"create_time\" DESC"));
    }

    @Test
    void defaultSortRemainsIdDesc() {
        stubTableWithJsonColumn();
        when(jdbcTemplate.queryForList(anyString(), any(MapSqlParameterSource.class)))
                .thenReturn(List.of());

        service.list("testtable", MetaDataQuery.of(Map.of(), 1, 10));

        assertTrue(capturedSql().contains("ORDER BY main.\"id\" DESC"));
    }

    @Test
    void unknownSortColumnRejected() {
        stubTableWithJsonColumn();

        assertThrows(MetaTableException.class,
                () -> service.list("testtable", new MetaDataQuery(Map.of(), 1, 10, "secret_col", "ASC", false)));
    }

    @Test
    void injectedSortValueRejected() {
        stubTableWithJsonColumn();

        assertThrows(MetaTableException.class,
                () -> service.list("testtable", new MetaDataQuery(Map.of(), 1, 10, "id; DROP TABLE x", "ASC", false)));
    }

    @Test
    void invalidOrderDirectionRejected() {
        stubTableWithJsonColumn();

        assertThrows(MetaTableException.class,
                () -> service.list("testtable", new MetaDataQuery(Map.of(), 1, 10, "id", "DESC; DROP TABLE x", false)));
    }

    @Test
    void skipCountOmitsCountQueryAndReturnsSentinelTotal() {
        stubTableWithJsonColumn();
        when(jdbcTemplate.queryForList(anyString(), any(MapSqlParameterSource.class)))
                .thenReturn(List.of());

        MetaPageResponse<Map<String, Object>> result = service.list("testtable", new MetaDataQuery(Map
                .of(), 2, 20, null, null, true));

        verify(jdbcTemplate, never()).queryForObject(anyString(), any(MapSqlParameterSource.class), eq(Long.class));
        assertEquals(-1L, result.getTotal());
    }

    @Test
    void countRunsByDefault() {
        stubTableWithJsonColumn();
        when(jdbcTemplate.queryForList(anyString(), any(MapSqlParameterSource.class)))
                .thenReturn(List.of());

        service.list("testtable", MetaDataQuery.of(Map.of(), 1, 10));

        verify(jdbcTemplate).queryForObject(anyString(), any(MapSqlParameterSource.class), eq(Long.class));
    }

    /** Extracts the single-segment JSON path literal and asserts every quote inside it is doubled. */
    private String capturedJsonPathLiteral() {
        String sql = capturedSql();
        int start = sql.indexOf(" ->> '");
        int end = sql.indexOf("' LIKE :", start);
        String literal = sql.substring(start + " ->> '".length(), end);
        assertEquals(0, countUnescapedQuotes(literal), "raw single quote must not survive in literal: " + literal);
        return literal;
    }

    private static int countUnescapedQuotes(String literal) {
        int count = 0;
        for (int i = 0; i < literal.length(); i++) {
            if (literal.charAt(i) == '\'') {
                if (i + 1 < literal.length() && literal.charAt(i + 1) == '\'') {
                    i++;
                } else {
                    count++;
                }
            }
        }
        return count;
    }

    private String capturedSql() {
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).queryForList(sqlCaptor.capture(), any(MapSqlParameterSource.class));
        return sqlCaptor.getValue();
    }

    private void stubTableWithJsonColumn() {
        MetaTable table = new MetaTable();
        table.setTableCode("testtable");
        table.setTablePrefix("meta_");
        MetaColumn column = new MetaColumn();
        column.setColumnCode("extra");
        column.setDataType(MetaColumnType.JSON);
        column.setSearchable(true);
        when(registry.find("testtable")).thenReturn(Optional.of(new TableSnapshot(table, List.of(column))));
        when(jdbcTemplate.queryForObject(anyString(), any(MapSqlParameterSource.class), eq(Long.class)))
                .thenReturn(0L);
    }
}
