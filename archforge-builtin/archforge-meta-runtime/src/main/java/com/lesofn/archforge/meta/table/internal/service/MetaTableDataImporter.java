package com.lesofn.archforge.meta.table.internal.service;

import static com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode.META_TABLE_NOT_EXISTS;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.dto.ImportResponse;
import com.lesofn.archforge.meta.table.api.enums.MetaDataFormat;
import com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry.TableSnapshot;
import com.lesofn.archforge.meta.table.internal.config.MetaTableTransferProperties;
import com.lesofn.archforge.meta.table.internal.datascope.MetaDataScopeFilter;
import com.lesofn.archforge.meta.table.internal.util.SqlIdentifier;
import com.lesofn.archforge.meta.table.internal.util.MetaTableRowDefaults;
import com.lesofn.archforge.meta.table.internal.util.MetaTableCsvCells;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableValidator;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableReferencePolicy;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableReferencePolicy.ReferenceTarget;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.BeanUtils;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.dao.DuplicateKeyException;

/**
 * 元表格数据导入器。
 */
@Component
@RequiredArgsConstructor
public class MetaTableDataImporter {

    private static final int READ_BUFFER_SIZE = 8192;

    private final MetaDefinitionRegistry registry;
    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final MetaTableValidator validator;
    private final MetaTableTransferProperties transferProperties;
    private final MetaDataScopeFilter dataScopeFilter;
    private final MetaTableReferencePolicy referencePolicy;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @org.springframework.transaction.annotation.Transactional
    public ImportResponse importData(String tableCode, MetaDataFormat format, InputStream in, Long currentUid) {
        byte[] payload = readPayload(in);
        if (format == MetaDataFormat.CSV) {
            return importCsv(tableCode, payload, currentUid);
        }
        if (format == MetaDataFormat.JSON) {
            return importJson(tableCode, payload, currentUid);
        }
        throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "不支持的导入格式: " + format);
    }

    private byte[] readPayload(InputStream in) {
        long maxBytes = transferProperties.getMaxFileBytes();
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[READ_BUFFER_SIZE];
        try (in) {
            int read;
            while ((read = in.read(chunk)) != -1) {
                if (buffer.size() + read > maxBytes) {
                    throw new MetaTableException("导入文件超过大小上限 " + maxBytes + " 字节");
                }
                buffer.write(chunk, 0, read);
            }
        } catch (IOException e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "读取导入文件失败: " + e.getMessage());
        }
        return buffer.toByteArray();
    }

    private ImportResponse importCsv(String tableCode, byte[] payload, Long currentUid) {
        ImportContext ctx = newContext(tableCode, currentUid);
        try (InputStreamReader reader = new InputStreamReader(new ByteArrayInputStream(payload), StandardCharsets.UTF_8);
                CSVParser parser = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).get().parse(
                        reader)) {
            Map<String, MetaColumn> headerToColumn = buildHeaderMapping(ctx.columns, parser.getHeaderNames());
            int rowNum = 1;
            for (CSVRecord record : parser) {
                rowNum++;
                Map<String, Object> row = new HashMap<>();
                for (String header : parser.getHeaderNames()) {
                    MetaColumn column = headerToColumn.get(normalizeHeader(header));
                    if (column == null) {
                        continue;
                    }
                    String value = record.get(header);
                    if (value != null && !value.isEmpty()) {
                        String decoded = MetaTableCsvCells.decode(value);
                        String converted = switch (column.getDataType()) {
                            case STRING, TEXT, ENUM -> decoded;
                            default -> decoded.trim();
                        };
                        row.put(column.getColumnCode(), converted);
                    }
                }
                processRow(ctx, row, rowNum);
            }
        } catch (IOException e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "读取 CSV 失败: " + e.getMessage());
        }
        return finish(ctx);
    }

    private ImportResponse importJson(String tableCode, byte[] payload, Long currentUid) {
        ImportContext ctx = newContext(tableCode, currentUid);
        try {
            JsonNode root = objectMapper.readTree(new ByteArrayInputStream(payload));
            if (!root.isArray()) {
                throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "JSON 导入数据必须是数组");
            }
            int rowNum = 0;
            for (JsonNode node : root) {
                rowNum++;
                if (!node.isObject()) {
                    recordError(ctx, rowNum, "不是对象");
                    continue;
                }
                Map<String, Object> row = new HashMap<>();
                ObjectNode objectNode = (ObjectNode) node;
                for (Map.Entry<String, JsonNode> entry : objectNode.properties()) {
                    row.put(entry.getKey(), jsonNodeToValue(entry.getValue()));
                }
                processRow(ctx, row, rowNum);
            }
        } catch (IOException e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "读取 JSON 失败: " + e.getMessage());
        }
        return finish(ctx);
    }

    private ImportContext newContext(String tableCode, Long currentUid) {
        TableSnapshot definition = registry.find(tableCode)
                .filter(s -> s.table().isEnabled())
                .orElseThrow(() -> new MetaTableException(META_TABLE_NOT_EXISTS));
        MetaTable table = definition.table();
        if (table.isManagedTable() && !table.isWriteEnabledColumn()) {
            throw new MetaTableException(MetaTableErrorCode.META_TABLE_READ_ONLY, "纳管的已有业务表默认只读；确需导入写入请先在定义中开启 writeEnabled");
        }
        ImportContext ctx = new ImportContext(table, definition.columns(), currentUid, transferProperties);
        for (MetaColumn column : ctx.referenceColumns) {
            ctx.referenceTargets.put(column.getColumnCode(), referencePolicy.resolve(column));
        }
        return ctx;
    }

    private void processRow(ImportContext ctx, Map<String, Object> row, int rowNum) {
        ctx.total++;
        if (ctx.total > ctx.maxRows) {
            throw new MetaTableException("导入行数超过上限 " + ctx.maxRows + "（读到第 " + ctx.total + " 行），未导入任何数据，请拆分文件后重试");
        }
        try {
            Map<String, Object> effectiveRow = MetaTableRowDefaults.apply(ctx.columns, row, ctx.currentUid);
            validator.validateInsertWithDefaults(row, effectiveRow, ctx.columns);
            checkReferences(ctx, effectiveRow);
            dataScopeFilter.checkRowInScope(ctx.columns, effectiveRow);
            ctx.pending.add(effectiveRow);
        } catch (MetaTableException e) {
            recordError(ctx, rowNum, e.getMessage());
        } catch (Exception e) {
            recordError(ctx, rowNum, e.getCause() != null ? e.getCause().getMessage() : e.getMessage());
        }
    }

    private void checkReferences(ImportContext ctx, Map<String, Object> row) {
        for (MetaColumn column : ctx.referenceColumns) {
            Object value = row.get(column.getColumnCode());
            if (value == null) {
                continue;
            }
            String cacheKey = column.getColumnCode() + ':' + value;
            // Only successful validations are cached — failures rethrow with their specific reason per row.
            // Cache lives on this ImportContext (one import call = one caller's data scope), never across users.
            if (ctx.referenceCache.containsKey(cacheKey)) {
                continue;
            }
            validator.validateReferenceValue(column, value, ctx.referenceTargets.getOrDefault(column.getColumnCode(), Optional
                    .empty()));
            ctx.referenceCache.put(cacheKey, Boolean.TRUE);
        }
    }

    private void recordError(ImportContext ctx, int rowNum, @Nullable String message) {
        ctx.failed++;
        if (ctx.errors.size() < ctx.maxErrors) {
            ctx.errors.add("第 " + rowNum + " 行: " + message);
        } else {
            ctx.errorTruncated = true;
        }
    }

    private ImportResponse finish(ImportContext ctx) {
        flushPending(ctx);
        return ImportResponse.of(ctx.total, ctx.success, ctx.failed, ctx.errors, ctx.errorTruncated);
    }

    private void flushPending(ImportContext ctx) {
        int size = ctx.pending.size();
        int start = 0;
        while (start < size) {
            Set<String> signature = ctx.pending.get(start).keySet();
            int end = start + 1;
            while (end < size && ctx.pending.get(end).keySet().equals(signature)) {
                end++;
            }
            insertRange(ctx, start, end, signature);
            start = end;
        }
        ctx.success = size;
    }

    private void insertRange(ImportContext ctx, int from, int to, Set<String> codes) {
        String sql = buildInsertSql(ctx.table, ctx.columns, codes);
        for (int start = from; start < to; start += ctx.batchSize) {
            int end = Math.min(start + ctx.batchSize, to);
            MapSqlParameterSource[] batch = new MapSqlParameterSource[end - start];
            for (int index = start; index < end; index++) {
                batch[index - start] = buildParams(ctx, ctx.pending.get(index), codes);
            }
            try {
                jdbcTemplate.batchUpdate(sql, batch);
            } catch (DuplicateKeyException e) {
                throw UniqueViolations.toValidationError(e, ctx.table.physicalTableName(), ctx.columns);
            }
        }
    }

    private String buildInsertSql(MetaTable table, List<MetaColumn> columns, Set<String> codes) {
        List<String> fields = new ArrayList<>(List.of(
                SqlIdentifier.quote("creator_id"),
                SqlIdentifier.quote("create_time"),
                SqlIdentifier.quote("updater_id"),
                SqlIdentifier.quote("update_time"),
                SqlIdentifier.quote("deleted")));
        List<String> placeholders = new ArrayList<>(List.of(
                ":creatorId", ":createTime", ":updaterId", ":updateTime", ":deleted"));
        for (MetaColumn column : columns) {
            if (codes.contains(column.getColumnCode())) {
                fields.add(SqlIdentifier.quote(column.getColumnCode()));
                placeholders.add(":" + column.getColumnCode());
            }
        }
        return String.format(
                "INSERT INTO %s (%s) VALUES (%s)",
                SqlIdentifier.quote(table.physicalTableName()),
                String.join(", ", fields),
                String.join(", ", placeholders));
    }

    private MapSqlParameterSource buildParams(ImportContext ctx, Map<String, Object> row, Set<String> codes) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        params.addValue("creatorId", ctx.currentUid);
        params.addValue("createTime", ctx.now);
        params.addValue("updaterId", ctx.currentUid);
        params.addValue("updateTime", ctx.now);
        params.addValue("deleted", 0);
        for (MetaColumn column : ctx.columns) {
            if (!codes.contains(column.getColumnCode())) {
                continue;
            }
            params.addValue(column.getColumnCode(), validator.convertValue(column, row.get(column.getColumnCode())));
        }
        return params;
    }

    private @Nullable Object jsonNodeToValue(JsonNode node) {
        if (node.isNull()) {
            return null;
        }
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        if (node.isNumber()) {
            return node.numberValue();
        }
        if (node.isTextual()) {
            return node.asText();
        }
        return node.toString();
    }

    private Map<String, MetaColumn> buildHeaderMapping(List<MetaColumn> columns, List<String> headers) {
        Map<String, MetaColumn> byCode = new HashMap<>();
        Map<String, MetaColumn> byName = new HashMap<>();
        for (MetaColumn column : columns) {
            byCode.put(normalizeHeader(column.getColumnCode()), column);
            if (column.getColumnName() != null) {
                byName.put(normalizeHeader(column.getColumnName()), column);
            }
        }

        Map<String, MetaColumn> result = new HashMap<>();
        for (String header : headers) {
            String key = normalizeHeader(header);
            MetaColumn column = byCode.get(key);
            if (column == null) {
                column = byName.get(key);
            }
            if (column != null) {
                result.put(key, column);
            }
        }
        return result;
    }

    private String normalizeHeader(String header) {
        return header == null ? "" : header.trim().toLowerCase(Locale.ROOT);
    }

    private static class ImportContext {
        final MetaTable table;
        final List<MetaColumn> columns;
        final List<MetaColumn> referenceColumns;
        final Long currentUid;
        final LocalDateTime now = LocalDateTime.now(ZoneId.systemDefault());
        final long maxRows;
        final int maxErrors;
        final int batchSize;
        int total;
        int success;
        int failed;
        boolean errorTruncated;
        final List<String> errors = new ArrayList<>();
        final List<Map<String, Object>> pending = new ArrayList<>();
        final Map<String, Boolean> referenceCache = new HashMap<>();
        final Map<String, Optional<ReferenceTarget>> referenceTargets = new HashMap<>();

        ImportContext(MetaTable table, List<MetaColumn> columns, Long currentUid,
                MetaTableTransferProperties properties) {
            this.table = table;
            this.currentUid = currentUid;
            this.maxRows = properties.getMaxImportRows();
            this.maxErrors = properties.getMaxErrorList();
            this.batchSize = properties.getImportBatchSize();
            // REFERENCE 存在性由 checkReferences 缓存校验，校验阶段按 INTEGER 只做数值解析避免逐行 COUNT。
            // 定义可能是 registry 的共享快照（pin 后跨请求复用）——只改副本，绝不就地改写。
            this.referenceColumns = columns.stream()
                    .filter(c -> c.getDataType() == MetaColumnType.REFERENCE)
                    .toList();
            this.columns = columns.stream()
                    .map(c -> c.getDataType() == MetaColumnType.REFERENCE ? asInteger(c) : c)
                    .toList();
        }

        private static MetaColumn asInteger(MetaColumn reference) {
            MetaColumn copy = new MetaColumn();
            BeanUtils.copyProperties(reference, copy);
            copy.setDataType(MetaColumnType.INTEGER);
            return copy;
        }
    }
}
