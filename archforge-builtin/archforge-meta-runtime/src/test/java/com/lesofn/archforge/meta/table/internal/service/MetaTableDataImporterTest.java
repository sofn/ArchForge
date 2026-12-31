package com.lesofn.archforge.meta.table.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.dto.ImportResponse;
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
import java.util.Optional;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

/** Unit tests for import limits, batching and the per-run reference existence cache. */
class MetaTableDataImporterTest {

    private NamedParameterJdbcTemplate jdbcTemplate;
    private MetaDefinitionRegistry registry;
    private MetaTableTransferProperties properties;
    private MetaTableDataImporter importer;
    private MetaTableValidator validator;
    private MetaTableReferencePolicy referencePolicy;
    private MetaDataScopeFilter scope;

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(NamedParameterJdbcTemplate.class);
        registry = mock(MetaDefinitionRegistry.class);
        properties = new MetaTableTransferProperties();
        scope = mock(MetaDataScopeFilter.class);
        when(scope.buildClause(any(), anyString(), any(MapSqlParameterSource.class), anyString())).thenReturn("");
        referencePolicy = new MetaTableReferencePolicy(registry, jdbcTemplate, scope);
        validator = new MetaTableValidator(referencePolicy);
        MetaTable target = new MetaTable();
        target.setId(5L);
        target.setTableCode("target");
        target.setTablePrefix("meta_");
        target.setStatus(1);
        when(registry.findByPhysicalTable("meta_target")).thenReturn(Optional.of(new TableSnapshot(target, List.of())));
        importer = new MetaTableDataImporter(registry, jdbcTemplate, validator, properties, scope, referencePolicy);
    }

    @Test
    void csvValidRowsAreBatchedIntoSingleInsert() {
        ImportResponse response = importCsv("""
                name,age
                a,1
                b,2
                c,3
                """);

        assertEquals(3, response.getTotal());
        assertEquals(3, response.getSuccess());
        assertEquals(0, response.getFailed());

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<SqlParameterSource[]> batchCaptor = ArgumentCaptor.forClass(SqlParameterSource[].class);
        verify(jdbcTemplate).batchUpdate(sqlCaptor.capture(), batchCaptor.capture());
        assertTrue(sqlCaptor.getValue().startsWith("INSERT INTO \"meta_t1\""));
        assertEquals(3, batchCaptor.getValue().length);
        MapSqlParameterSource first = (MapSqlParameterSource) batchCaptor.getValue()[0];
        assertEquals("a", first.getValue("name"));
        assertEquals(1L, first.getValue("age"));
        assertEquals(0, first.getValue("deleted"));
    }

    @Test
    void csvInvalidRowIsRecordedWhileValidRowsStillBatch() {
        ImportResponse response = importCsv("""
                name,age
                a,1
                b,not-a-number
                c,3
                """);

        assertEquals(3, response.getTotal());
        assertEquals(2, response.getSuccess());
        assertEquals(1, response.getFailed());
        assertTrue(response.getErrors().get(0).startsWith("第 3 行: "), response.getErrors().toString());
        assertTrue(response.getErrors().get(0).contains("10408"));

        ArgumentCaptor<SqlParameterSource[]> batchCaptor = ArgumentCaptor.forClass(SqlParameterSource[].class);
        verify(jdbcTemplate).batchUpdate(anyString(), batchCaptor.capture());
        assertEquals(2, batchCaptor.getValue().length);
    }

    @Test
    void oversizedFileIsRejectedBeforeParse() {
        properties.setMaxFileBytes(16);

        MetaTableException e = assertThrows(
                MetaTableException.class,
                () -> importCsv("name,age\naaaa,11111\nbbbb,22222\n"));

        assertTrue(String.valueOf(e.getMessage()).contains("大小上限 16"));
        verify(jdbcTemplate, times(0)).batchUpdate(anyString(), any(SqlParameterSource[].class));
    }

    @Test
    void rowCountBeyondLimitIsRejectedWithProcessedCount() {
        properties.setMaxImportRows(2);

        MetaTableException e = assertThrows(
                MetaTableException.class,
                () -> importCsv("""
                        name,age
                        a,1
                        b,2
                        c,3
                        """));

        assertTrue(String.valueOf(e.getMessage()).contains("未导入任何数据"));
        verify(jdbcTemplate, times(0)).batchUpdate(anyString(), any(SqlParameterSource[].class));
    }

    @Test
    void errorListIsCappedAndFlaggedTruncated() {
        properties.setMaxErrorList(2);

        ImportResponse response = importCsv("""
                name,age
                a,bad
                b,bad
                c,bad
                d,bad
                e,bad
                """);

        assertEquals(5, response.getTotal());
        assertEquals(5, response.getFailed());
        assertEquals(2, response.getErrors().size());
        assertTrue(response.isErrorTruncated());
    }

    @Test
    void duplicateReferenceValuesHitDatabaseOnlyOnce() {
        when(jdbcTemplate.queryForObject(anyString(), any(SqlParameterSource.class), eq(Integer.class)))
                .thenReturn(1);

        ImportResponse response = importCsv(refColumns(), """
                ref,name
                7,a
                7,b
                """);

        assertEquals(2, response.getSuccess());
        verify(jdbcTemplate, times(1)).queryForObject(anyString(), any(SqlParameterSource.class), eq(Integer.class));

        ArgumentCaptor<SqlParameterSource[]> batchCaptor = ArgumentCaptor.forClass(SqlParameterSource[].class);
        verify(jdbcTemplate).batchUpdate(anyString(), batchCaptor.capture());
        assertEquals(7L, ((MapSqlParameterSource) batchCaptor.getValue()[0]).getValue("ref"));
    }

    @Test
    void distinctReferenceValuesResolveTargetMetadataOncePerImport() {
        when(jdbcTemplate.queryForObject(anyString(), any(SqlParameterSource.class), eq(Integer.class)))
                .thenReturn(1);

        ImportResponse response = importCsv(refColumns(), "ref,name\n7,a\n8,b\n9,c\n");

        assertEquals(3, response.getSuccess());
        verify(registry, times(1)).findByPhysicalTable("meta_target");
        verify(scope, times(1)).buildClause(any(), eq("ref"), any(MapSqlParameterSource.class), eq("refds_"));
        verify(jdbcTemplate, times(3)).queryForObject(anyString(), any(SqlParameterSource.class), eq(Integer.class));
    }

    @Test
    void referenceQueryScopeIsCompiledPerImportAndValuesRemainBound() {
        when(jdbcTemplate.queryForObject(anyString(), any(SqlParameterSource.class), eq(Integer.class))).thenReturn(1);
        java.util.concurrent.atomic.AtomicLong user = new java.util.concurrent.atomic.AtomicLong(42L);
        when(scope.buildClause(any(), eq("ref"), any(MapSqlParameterSource.class), eq("refds_"))).thenAnswer(call -> {
            MapSqlParameterSource params = call.getArgument(2);
            params.addValue("refds_dsUid", user.get());
            return " AND ref.owner_id = :refds_dsUid";
        });
        assertEquals(2, importCsv(refColumns(), "ref,name\n7,a\n7,b\n").getSuccess());
        user.set(99L);
        assertEquals(1, importCsv(refColumns(), "ref,name\n7,c\n").getSuccess());

        ArgumentCaptor<SqlParameterSource> params = ArgumentCaptor.forClass(SqlParameterSource.class);
        verify(jdbcTemplate, times(2)).queryForObject(anyString(), params.capture(), eq(Integer.class));
        assertEquals(42L, params.getAllValues().get(0).getValue("refds_dsUid"));
        assertEquals(99L, params.getAllValues().get(1).getValue("refds_dsUid"));
        assertEquals(7L, params.getAllValues().get(0).getValue("id"));
        verify(scope, times(2)).buildClause(any(), eq("ref"), any(MapSqlParameterSource.class), eq("refds_"));
    }

    @Test
    void invalidReferenceIdentifiersNeverReachTheDefinitionRegistryOrJdbc() {
        List<MetaColumn> columns = refColumns();
        columns.getFirst().setReferenceTable("meta_target; DROP TABLE target");

        ImportResponse response = importCsv(columns, "ref,name\n7,a\n");

        assertEquals(1, response.getFailed());
        verify(registry, times(0)).findByPhysicalTable(anyString());
        verify(jdbcTemplate, times(0)).queryForObject(anyString(), any(SqlParameterSource.class), eq(Integer.class));
    }

    @Test
    void absentTargetIsCachedButAnUnusedNullableReferenceDoesNotRejectRows() {
        when(registry.findByPhysicalTable("meta_target")).thenReturn(Optional.empty());

        ImportResponse response = importCsv(refColumns(), "ref,name\n7,a\n8,b\n,c\n");

        assertEquals(1, response.getSuccess());
        assertEquals(2, response.getFailed());
        verify(registry, times(1)).findByPhysicalTable("meta_target");
        verify(jdbcTemplate, times(0)).queryForObject(anyString(), any(SqlParameterSource.class), eq(Integer.class));
    }

    @Test
    void missingReferenceFailsEveryDependentRow() {
        when(jdbcTemplate.queryForObject(anyString(), any(SqlParameterSource.class), eq(Integer.class)))
                .thenReturn(0);

        ImportResponse response = importCsv(refColumns(), """
                ref,name
                7,a
                8,b
                """);

        assertEquals(0, response.getSuccess());
        assertEquals(2, response.getFailed());
        assertTrue(response.getErrors().get(0).contains("不存在、已删除或不在数据范围内: 7"));
    }

    @Test
    void importNeverMutatesTheDefinitionColumns() {
        // Definitions can be a pinned snapshot shared by every request (MetaDefinitionRegistry).
        List<MetaColumn> columns = refColumns();
        when(jdbcTemplate.queryForObject(anyString(), any(SqlParameterSource.class), eq(Integer.class)))
                .thenReturn(1);

        importCsv(columns, """
                ref,name
                7,a
                """);

        assertEquals(MetaColumnType.REFERENCE, columns.get(0).getDataType());
    }

    @Test
    void jsonArrayPayloadImportsAndNonArrayRootIsRejected() {
        ImportResponse response = importJson("""
                [{"name":"a","age":1},{"name":"b","age":2}]
                """);
        assertEquals(2, response.getSuccess());

        assertThrows(MetaTableException.class, () -> importJson("{\"name\":\"a\"}"));
    }

    @Test
    void omittedVisibleAndHiddenOwnersDefaultToTheImportingUser() {
        for (boolean hidden : List.of(false, true)) {
            org.mockito.Mockito.clearInvocations(jdbcTemplate);
            MetaColumn owner = column("owner", "负责人", MetaColumnType.INTEGER);
            owner.setOwnerColumn(true);
            owner.setRequired(true);
            owner.setHidden(hidden);
            List<MetaColumn> columns = List.of(column("name", "名称", MetaColumnType.STRING), owner);

            ImportResponse result = importCsv(columns, "name\na\n");

            assertEquals(1, result.getSuccess(), result.getErrors().toString());
            ArgumentCaptor<SqlParameterSource[]> batch = ArgumentCaptor.forClass(SqlParameterSource[].class);
            verify(jdbcTemplate).batchUpdate(anyString(), batch.capture());
            assertEquals(9L, batch.getValue()[0].getValue("owner"));
        }
    }

    @Test
    void explicitHiddenOwnerStillRejectsTheCallerValue() {
        MetaColumn owner = column("owner", "负责人", MetaColumnType.INTEGER);
        owner.setOwnerColumn(true);
        owner.setHidden(true);

        ImportResponse result = importJson(List.of(owner), "[{\"owner\":9}]");

        assertEquals(1, result.getFailed());
        assertTrue(result.getErrors().getFirst().contains("不允许写入"));
        verify(jdbcTemplate, times(0)).batchUpdate(anyString(), any(SqlParameterSource[].class));
    }

    @Test
    void csvExportThenImportPreservesFormulaTextApostrophesAndWhitespace() {
        List<String> values = List.of("@handle", "=1+1", "+formula", "-formula", "\ttext", "\rtext",
                "'@literal", "'plain", "''twice", "  spaced  ", "-12.50", "comma,quote\"");
        MetaColumn name = column("name", "名称", MetaColumnType.STRING);
        name.setListVisible(true);
        List<MetaColumn> columns = List.of(name);
        when(registry.find("t1")).thenReturn(Optional.of(new TableSnapshot(stubTable(), columns)));
        when(jdbcTemplate.queryForObject(anyString(), any(SqlParameterSource.class), eq(Long.class)))
                .thenReturn((long) values.size());
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            rows.add(Map.of("id", (long) i + 1, "name", values.get(i)));
        }
        when(jdbcTemplate.queryForList(anyString(), any(SqlParameterSource.class))).thenReturn(rows);
        MetaTableDataExporter exporter = new MetaTableDataExporter(jdbcTemplate, registry, validator, properties, mock(
                MetaDataScopeFilter.class), referencePolicy);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        exporter.export("t1", MetaDataFormat.CSV, out);

        ImportResponse result = importCsv(columns, out.toString(StandardCharsets.UTF_8));

        assertEquals(values.size(), result.getSuccess(), result.getErrors().toString());
        ArgumentCaptor<SqlParameterSource[]> batch = ArgumentCaptor.forClass(SqlParameterSource[].class);
        verify(jdbcTemplate).batchUpdate(anyString(), batch.capture());
        for (int i = 0; i < values.size(); i++) {
            assertEquals(values.get(i), batch.getValue()[i].getValue("name"));
        }
    }

    private ImportResponse importCsv(List<MetaColumn> columns, String csv) {
        return doImport(MetaDataFormat.CSV, columns, csv);
    }

    private ImportResponse importJson(List<MetaColumn> columns, String json) {
        return doImport(MetaDataFormat.JSON, columns, json);
    }

    private ImportResponse doImport(MetaDataFormat format, List<MetaColumn> columns, String payload) {
        when(registry.find("t1")).thenReturn(Optional.of(new TableSnapshot(stubTable(), columns)));
        return importer.importData(
                "t1",
                format,
                new ByteArrayInputStream(payload.getBytes(StandardCharsets.UTF_8)),
                9L);
    }

    private ImportResponse importCsv(String csv) {
        return importCsv(basicColumns(), csv);
    }

    private ImportResponse importJson(String json) {
        return importJson(basicColumns(), json);
    }

    private MetaTable stubTable() {
        MetaTable table = new MetaTable();
        table.setTableCode("t1");
        table.setTablePrefix("meta_");
        table.setStatus(1);
        return table;
    }

    private List<MetaColumn> basicColumns() {
        MetaColumn name = column("name", "名称", MetaColumnType.STRING);
        MetaColumn age = column("age", "年龄", MetaColumnType.INTEGER);
        List<MetaColumn> columns = new ArrayList<>();
        columns.add(name);
        columns.add(age);
        return columns;
    }

    private List<MetaColumn> refColumns() {
        MetaColumn ref = column("ref", "引用", MetaColumnType.REFERENCE);
        ref.setReferenceTable("meta_target");
        ref.setReferenceColumn("id");
        MetaColumn name = column("name", "名称", MetaColumnType.STRING);
        List<MetaColumn> columns = new ArrayList<>();
        columns.add(ref);
        columns.add(name);
        return columns;
    }

    private MetaColumn column(String code, String name, MetaColumnType type) {
        MetaColumn column = new MetaColumn();
        column.setColumnCode(code);
        column.setColumnName(name);
        column.setDataType(type);
        return column;
    }
}
