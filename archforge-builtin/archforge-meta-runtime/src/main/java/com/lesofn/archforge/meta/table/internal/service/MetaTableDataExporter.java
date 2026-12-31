package com.lesofn.archforge.meta.table.internal.service;

import static com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode.META_TABLE_NOT_EXISTS;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.enums.MetaDataFormat;
import com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry.TableSnapshot;
import com.lesofn.archforge.meta.table.internal.config.MetaTableTransferProperties;
import com.lesofn.archforge.meta.table.internal.datascope.MetaDataScopeFilter;
import com.lesofn.archforge.meta.table.internal.util.SqlIdentifier;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableValidator;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.jspecify.annotations.Nullable;
import org.postgresql.util.PGobject;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 元表格数据导出器。
 */
@Component
@RequiredArgsConstructor
public class MetaTableDataExporter {

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final MetaDefinitionRegistry registry;
    private final MetaTableValidator validator;
    private final MetaTableTransferProperties transferProperties;
    private final MetaDataScopeFilter dataScopeFilter;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public void export(String tableCode, MetaDataFormat format, OutputStream out) {
        export(tableCode, format, null, out);
    }

    public void export(String tableCode, MetaDataFormat format, @Nullable Map<String, Object> filters, OutputStream out) {
        TableSnapshot definition = registry.find(tableCode)
                .filter(s -> s.table().isEnabled())
                .orElseThrow(() -> new MetaTableException(META_TABLE_NOT_EXISTS));
        MetaTable table = definition.table();
        List<MetaColumn> columns = definition.columns();
        MetaTableQueryFilters.FilterCondition filter = MetaTableQueryFilters.build(validator, columns, filters, "main");
        enforceRowLimit(table, columns, filter);

        switch (format) {
            case EXCEL -> exportExcel(table, columns, filter, out);
            case CSV -> exportCsv(table, columns, filter, out);
            case JSON -> exportJson(table, columns, filter, out);
            default -> throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "不支持的导出格式: " + format);
        }
    }

    private void enforceRowLimit(MetaTable table, List<MetaColumn> columns, MetaTableQueryFilters.FilterCondition filter) {
        MapSqlParameterSource params = new MapSqlParameterSource(filter.params().getValues());
        String scopeClause = dataScopeFilter.buildClause(columns, "main", params);
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + SqlIdentifier.quote(table.physicalTableName()) + " main WHERE main.deleted = 0" +
                        filter.sql() + scopeClause,
                params, Long.class);
        long maxRows = transferProperties.getMaxExportRows();
        if (total != null && total > maxRows) {
            throw new MetaTableException("导出行数 " + total + " 超过上限 " + maxRows + "，请添加过滤条件缩小导出范围");
        }
    }

    private void exportExcel(MetaTable table, List<MetaColumn> columns, MetaTableQueryFilters.FilterCondition filter,
            OutputStream out) {
        List<MetaColumn> visibleColumns = columns.stream()
                .filter(MetaColumn::isListVisibleColumn)
                .filter(c -> !c.isHiddenColumn())
                .toList();
        List<String> headers = visibleColumns.stream()
                .map(MetaColumn::getColumnName)
                .toList();
        try (Workbook workbook = new Workbook(out, "ArchForge", "1.0")) {
            Worksheet worksheet = workbook.newWorksheet(table.getTableName());
            for (int c = 0; c < headers.size(); c++) {
                worksheet.value(0, c, headers.get(c));
            }
            int[] rowIndex = {
                    1
            };
            forEachRow(table, columns, filter, row -> {
                int r = rowIndex[0]++;
                for (int c = 0; c < visibleColumns.size(); c++) {
                    String value = java.util.Objects.requireNonNullElse(sanitizeCell(validator.formatValue(visibleColumns.get(
                            c),
                            getExportValue(visibleColumns.get(c), row))), "");
                    if (!value.isEmpty()) {
                        worksheet.value(r, c, value);
                    }
                }
            });
        } catch (IOException e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "导出 Excel 失败");
        }
    }

    private void exportCsv(MetaTable table, List<MetaColumn> columns, MetaTableQueryFilters.FilterCondition filter,
            OutputStream out) {
        List<MetaColumn> visibleColumns = columns.stream()
                .filter(MetaColumn::isListVisibleColumn)
                .filter(c -> !c.isHiddenColumn())
                .toList();

        List<String> headers = visibleColumns.stream()
                .map(MetaColumn::getColumnName)
                .toList();

        try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
                CSVPrinter printer = new CSVPrinter(writer, CSVFormat.DEFAULT.builder().setHeader(headers.toArray(
                        new String[0])).get())) {
            forEachRow(table, columns, filter, row -> {
                List<String> values = visibleColumns.stream()
                        .map(c -> java.util.Objects.requireNonNullElse(sanitizeCell(formatCsvValue(c, row)), ""))
                        .toList();
                printer.printRecord(values);
            });
            printer.flush();
        } catch (IOException e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "导出 CSV 失败");
        }
    }

    private void exportJson(MetaTable table, List<MetaColumn> columns, MetaTableQueryFilters.FilterCondition filter,
            OutputStream out) {
        List<MetaColumn> exportedColumns = columns.stream().filter(c -> !c.isHiddenColumn()).toList();
        try (JsonGenerator generator = objectMapper.getFactory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.setCodec(objectMapper);
            generator.useDefaultPrettyPrinter();
            generator.writeStartArray();
            forEachRow(table, columns, filter, row -> {
                Map<String, Object> item = new LinkedHashMap<>();
                for (MetaColumn column : exportedColumns) {
                    item.put(column.getColumnCode(), toJsonValue(row.get(column.getColumnCode())));
                }
                generator.writeObject(item);
            });
            generator.writeEndArray();
            generator.flush();
        } catch (IOException e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "导出 JSON 失败");
        }
    }

    private void forEachRow(MetaTable table, List<MetaColumn> columns, MetaTableQueryFilters.FilterCondition filter,
            RowConsumer consumer) throws IOException {
        String physicalName = SqlIdentifier.quote(table.physicalTableName());
        String mainAlias = "main";
        List<String> selectColumns = ReferenceDisplayBuilder.buildSelectColumns(columns, mainAlias);
        // Keep PostgreSQL's explicit TIMESTAMPTZ offset instead of JDBC's local Timestamp mapping.
        for (MetaColumn column : columns) {
            if (!column.isHiddenColumn() && column.getDataType() == MetaColumnType.TIMESTAMPTZ) {
                String quoted = SqlIdentifier.quote(column.getColumnCode());
                String expression = mainAlias + "." + quoted;
                selectColumns.replaceAll(selected -> selected.equals(expression)
                        ? expression + "::text AS " + quoted
                        : selected);
            }
        }
        MapSqlParameterSource queryParams = new MapSqlParameterSource(filter.params().getValues());
        String scopeClause = dataScopeFilter.buildClause(columns, mainAlias, queryParams);
        List<String> joins = ReferenceDisplayBuilder.buildJoins(columns, mainAlias,
                column -> referenceScopeClause(column, queryParams));
        String querySql = "SELECT " + String.join(", ", selectColumns) + " FROM " + physicalName + " " + mainAlias +
                " " + String.join(" ", joins) + " WHERE " + mainAlias + ".deleted = 0 AND " + mainAlias +
                ".id > :lastId" + filter.sql() + scopeClause + " ORDER BY " + mainAlias + ".id ASC LIMIT :chunkSize";
        int chunkSize = transferProperties.getExportChunkSize();
        long lastId = 0L;
        while (true) {
            MapSqlParameterSource params = new MapSqlParameterSource(queryParams.getValues());
            params.addValue("lastId", lastId);
            params.addValue("chunkSize", chunkSize);
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(querySql, params);
            if (rows.isEmpty()) {
                break;
            }
            for (Map<String, Object> row : rows) {
                consumer.accept(row);
            }
            lastId = ((Number) java.util.Objects.requireNonNull(rows.get(rows.size() - 1).get("id"))).longValue();
            if (rows.size() < chunkSize) {
                break;
            }
        }
    }

    private String referenceScopeClause(MetaColumn column, MapSqlParameterSource params) {
        String refTable = column.getReferenceTable();
        if (refTable == null || SqlIdentifier.isPlatformTableName(refTable)) {
            return "";
        }
        return registry.findByPhysicalTable(refTable).map(target -> {
            if (ReferenceDisplayBuilder.referencesHiddenColumn(column, target.columns())) {
                return " AND 1 = 0";
            }
            return dataScopeFilter.buildClause(target.columns(), ReferenceDisplayBuilder.refAlias(column.getColumnCode()),
                    params, "dsr_" + column.getColumnCode() + "_");
        }).orElse(" AND 1 = 0");
    }

    private @Nullable Object getExportValue(MetaColumn column, Map<String, Object> row) {
        if (column.getDataType() == MetaColumnType.REFERENCE) {
            Object display = row.get(column.getColumnCode() + "_display");
            if (display != null) {
                return display;
            }
        }
        return row.get(column.getColumnCode());
    }

    /**
     * Canonical machine values for CSV so exported CSV can be imported back without label/type mismatch
     * (raw FK for REFERENCE, true/false for BOOLEAN, raw option value for ENUM, JSON text for JSON/arrays).
     */
    private String formatCsvValue(MetaColumn column, Map<String, Object> row) {
        Object value = row.get(column.getColumnCode());
        if (value == null) {
            return "";
        }
        return switch (column.getDataType()) {
            case REFERENCE, INTEGER, FILE, IMAGE, STRING, TEXT, UUID -> value.toString();
            case BOOLEAN -> String.valueOf(value);
            case ENUM -> value.toString();
            case TIMESTAMPTZ -> value.toString();
            case DATE, DATETIME -> {
                if (value instanceof Timestamp timestamp) {
                    yield timestamp.toLocalDateTime().toString();
                }
                if (value instanceof Date date) {
                    yield date.toLocalDate().toString();
                }
                yield value.toString();
            }
            case JSON, GEO, MULTI_IMAGE -> value instanceof PGobject pgObject ? java.util.Objects.requireNonNullElse(
                    pgObject.getValue(), "") : value.toString();
            case ARRAY -> formatCsvArray(value);
            default -> validator.formatValue(column, value);
        };
    }

    private String formatCsvArray(Object value) {
        if (value instanceof Array sqlArray) {
            try {
                return objectMapper.writeValueAsString(sqlArray.getArray());
            } catch (SQLException | IOException e) {
                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "读取数组字段失败");
            }
        }
        String raw = value instanceof PGobject pgObject ? pgObject.getValue() : value.toString();
        if (raw != null && raw.length() >= 2 && raw.startsWith("{") && raw.endsWith("}")) {
            return "[" + raw.substring(1, raw.length() - 1) + "]";
        }
        return java.util.Objects.requireNonNullElse(raw, "");
    }

    private @Nullable String sanitizeCell(@Nullable String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        if (isNumericText(value)) {
            return value;
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
            return "'" + value;
        }
        return value;
    }

    private static boolean isNumericText(String value) {
        if (value.length() > 64) {
            return false;
        }
        try {
            new BigDecimal(value);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private @Nullable Object toJsonValue(@Nullable Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value;
        }
        if (value instanceof PGobject pgObject) {
            String raw = pgObject.getValue();
            String type = pgObject.getType();
            if (raw != null && type != null && ("json".equalsIgnoreCase(type) || "jsonb".equalsIgnoreCase(type))) {
                try {
                    return objectMapper.readTree(raw);
                } catch (IOException e) {
                    return raw;
                }
            }
            return raw;
        }
        if (value instanceof Array sqlArray) {
            try {
                Object array = sqlArray.getArray();
                if (array instanceof Object[] array2) {
                    return Arrays.asList(array2);
                }
                return array.toString();
            } catch (SQLException e) {
                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "读取数组字段失败");
            }
        }
        return value.toString();
    }

    private interface RowConsumer {
        void accept(Map<String, Object> row) throws IOException;
    }
}
