package com.lesofn.archforge.meta.table.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.enums.MetaDataFormat;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry.TableSnapshot;
import com.lesofn.archforge.meta.table.internal.config.MetaTableTransferProperties;
import com.lesofn.archforge.meta.table.internal.datascope.MetaDataScopeFilter;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableValidator;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableReferencePolicy;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.stream.Collectors;
import org.postgresql.util.PGobject;
import static org.junit.jupiter.api.Assertions.assertFalse;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.dhatim.fastexcel.reader.Row;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/** Unit tests for export row caps, keyset chunked reads and formula-injection neutralization. */
class MetaTableDataExporterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private NamedParameterJdbcTemplate jdbcTemplate;
    private MetaDefinitionRegistry registry;
    private MetaTableTransferProperties properties;
    private MetaTableDataExporter exporter;

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(NamedParameterJdbcTemplate.class);
        registry = mock(MetaDefinitionRegistry.class);
        properties = new MetaTableTransferProperties();
        MetaDataScopeFilter dataScopeFilter = mock(MetaDataScopeFilter.class);
        when(dataScopeFilter.buildClause(any(), anyString(), any(MapSqlParameterSource.class))).thenReturn("");
        when(dataScopeFilter.buildClause(any(), anyString(), any(MapSqlParameterSource.class), anyString())).thenReturn("");
        MetaTableReferencePolicy policy = new MetaTableReferencePolicy(registry, jdbcTemplate, dataScopeFilter);
        exporter = new MetaTableDataExporter(jdbcTemplate, registry, new MetaTableValidator(), properties, dataScopeFilter, policy);
        when(registry.find("t1")).thenReturn(Optional.of(new TableSnapshot(stubTable(), nameColumns())));
        when(jdbcTemplate.queryForObject(contains("COUNT(*)"), any(SqlParameterSource.class), eq(Long.class)))
                .thenReturn(2L);
    }

    @Test
    void csvExportNeutralizesFormulaPrefixesAndUsesKeysetChunks() throws Exception {
        properties.setExportChunkSize(2);
        when(jdbcTemplate.queryForList(anyString(), any(SqlParameterSource.class)))
                .thenReturn(List.of(row(1L, "=cmd|/c calc"), row(2L, "+add")))
                .thenReturn(List.of(row(3L, "plain")));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.export("t1", MetaDataFormat.CSV, out);

        String csv = out.toString(StandardCharsets.UTF_8);
        List<String> lines = csv.lines().collect(Collectors.toList());
        assertEquals("名称", lines.get(0));
        assertTrue(lines.get(1).contains("'=cmd|/c calc"), csv);
        assertTrue(lines.get(2).contains("'+add"), csv);
        assertEquals("plain", lines.get(3));

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<SqlParameterSource> paramCaptor = ArgumentCaptor.forClass(SqlParameterSource.class);
        verify(jdbcTemplate, times(2)).queryForList(sqlCaptor.capture(), paramCaptor.capture());
        String sql = sqlCaptor.getValue();
        assertTrue(sql.contains("deleted = 0 AND main.id > :lastId"));
        assertTrue(sql.contains("ORDER BY main.id ASC LIMIT :chunkSize"));
        assertEquals(0L, paramCaptor.getAllValues().get(0).getValue("lastId"));
        assertEquals(2L, paramCaptor.getAllValues().get(1).getValue("lastId"));
    }

    @Test
    void excelExportStreamsSanitizedCells() throws Exception {
        when(jdbcTemplate.queryForList(anyString(), any(SqlParameterSource.class)))
                .thenReturn(List.of(row(1L, "@at"), row(2L, "-minus")))
                .thenReturn(List.of());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.export("t1", MetaDataFormat.EXCEL, out);

        try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            List<List<String>> grid;
            try (java.util.stream.Stream<Row> rows = workbook.getFirstSheet().openStream()) {
                grid = rows.map(r -> r.stream()
                        .map(c -> c == null ? "" : c.getRawValue())
                        .collect(Collectors.toList()))
                        .collect(Collectors.toList());
            }
            assertEquals(3, grid.size());
            assertEquals("名称", grid.get(0).get(0));
            assertEquals("'@at", grid.get(1).get(0));
            assertEquals("'-minus", grid.get(2).get(0));
        }
    }

    @Test
    void jsonExportStreamsArrayWithoutCellMutation() throws Exception {
        when(jdbcTemplate.queryForList(anyString(), any(SqlParameterSource.class)))
                .thenReturn(List.of(row(1L, "=keep")))
                .thenReturn(List.of());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.export("t1", MetaDataFormat.JSON, out);

        JsonNode root = objectMapper.readTree(out.toByteArray());
        assertTrue(root.isArray());
        assertEquals(1, root.size());
        assertEquals("=keep", root.get(0).get("name").asText());
        assertEquals(1L, root.get(0).get("id").asLong());
    }

    @Test
    void exportBeyondRowCapIsRejectedWithFilterHint() {
        when(jdbcTemplate.queryForObject(contains("COUNT(*)"), any(SqlParameterSource.class), eq(Long.class)))
                .thenReturn(50_001L);

        MetaTableException e = assertThrows(
                MetaTableException.class,
                () -> exporter.export("t1", MetaDataFormat.CSV, new ByteArrayOutputStream()));

        assertTrue(String.valueOf(e.getMessage()).contains("超过上限 50000"));
        assertTrue(String.valueOf(e.getMessage()).contains("过滤条件"));
    }

    @Test
    void negativeDecimalIsNotPrefixedAndFormulaStillSanitized() {
        when(jdbcTemplate.queryForList(anyString(), any(SqlParameterSource.class)))
                .thenReturn(List.of(row(1L, "-12.50"), row(2L, "-formula")), List.of());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.export("t1", MetaDataFormat.CSV, out);

        String csv = out.toString(StandardCharsets.UTF_8);
        assertTrue(csv.contains("-12.50"), csv);
        assertTrue(!csv.contains("'-12.50"), csv);
        assertTrue(csv.contains("'-formula"), csv);
    }

    @Test
    void exportWithFiltersAppliesFilterToCountAndRows() {
        MetaColumn searchable = nameColumns().get(1);
        searchable.setSearchable(true);
        when(registry.find("t1")).thenReturn(Optional.of(new TableSnapshot(stubTable(), List.of(searchable))));
        when(jdbcTemplate.queryForList(anyString(), any(SqlParameterSource.class)))
                .thenReturn(List.of(row(1L, "a")), List.of());
        Map<String, Object> filters = Map.of("name", "a");

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.export("t1", MetaDataFormat.CSV, filters, out);

        ArgumentCaptor<String> countSql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).queryForObject(countSql.capture(), any(SqlParameterSource.class), eq(Long.class));
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).queryForList(sqlCaptor.capture(), any(SqlParameterSource.class));
        assertTrue(countSql.getValue().contains("filter_0"), countSql.getValue());
        assertTrue(sqlCaptor.getValue().contains("filter_0"), sqlCaptor.getValue());
    }

    @Test
    void hiddenColumnIsExcludedFromCsvAndJsonExports() throws Exception {
        MetaColumn hidden = new MetaColumn();
        hidden.setColumnCode("secret");
        hidden.setColumnName("内部备注");
        hidden.setDataType(MetaColumnType.STRING);
        hidden.setListVisible(true);
        hidden.setHidden(true);
        MetaColumn normal = nameColumns().get(1);
        when(registry.find("t1")).thenReturn(Optional.of(new TableSnapshot(stubTable(), List.of(normal, hidden))));
        Map<String, Object> rowMap = new LinkedHashMap<>(row(1L, "visible"));
        rowMap.put("secret", "classified");
        when(jdbcTemplate.queryForList(anyString(), any(SqlParameterSource.class))).thenReturn(List.of(rowMap), List.of());

        ByteArrayOutputStream csvOut = new ByteArrayOutputStream();
        exporter.export("t1", MetaDataFormat.CSV, csvOut);
        assertFalse(csvOut.toString(StandardCharsets.UTF_8).contains("classified"));
        assertFalse(csvOut.toString(StandardCharsets.UTF_8).contains("内部备注"));

        ByteArrayOutputStream jsonOut = new ByteArrayOutputStream();
        exporter.export("t1", MetaDataFormat.JSON, jsonOut);
        assertFalse(jsonOut.toString(StandardCharsets.UTF_8).contains("classified"));
        assertFalse(jsonOut.toString(StandardCharsets.UTF_8).contains("secret"));
    }

    @Test
    void jsonExportEmitsJsonbAsStructuredValue() throws Exception {
        PGobject json = new PGobject();
        json.setType("jsonb");
        json.setValue("{\"k\": 1}");
        Map<String, Object> rowMap = new LinkedHashMap<>(row(1L, "x"));
        rowMap.put("extra", json);
        MetaColumn extra = new MetaColumn();
        extra.setColumnCode("extra");
        extra.setColumnName("扩展");
        extra.setDataType(MetaColumnType.JSON);
        extra.setListVisible(true);
        when(registry.find("t1")).thenReturn(Optional.of(new TableSnapshot(stubTable(), List.of(extra))));
        when(jdbcTemplate.queryForList(anyString(), any(SqlParameterSource.class))).thenReturn(List.of(rowMap), List.of());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.export("t1", MetaDataFormat.JSON, out);

        JsonNode root = objectMapper.readTree(out.toByteArray());
        assertTrue(root.get(0).get("extra").isObject(), root.toString());
        assertEquals(1, root.get(0).get("extra").get("k").asInt());
    }

    private MetaTable stubTable() {
        MetaTable table = new MetaTable();
        table.setTableCode("t1");
        table.setTableName("导出表");
        table.setTablePrefix("meta_");
        table.setStatus(1);
        return table;
    }

    private List<MetaColumn> nameColumns() {
        MetaColumn id = new MetaColumn();
        id.setColumnCode("id");
        id.setColumnName("ID");
        id.setDataType(MetaColumnType.INTEGER);
        MetaColumn name = new MetaColumn();
        name.setColumnCode("name");
        name.setColumnName("名称");
        name.setDataType(MetaColumnType.STRING);
        name.setListVisible(true);
        List<MetaColumn> columns = new ArrayList<>();
        columns.add(id);
        columns.add(name);
        return columns;
    }

    private Map<String, Object> row(long id, String name) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("name", name);
        return row;
    }
}
