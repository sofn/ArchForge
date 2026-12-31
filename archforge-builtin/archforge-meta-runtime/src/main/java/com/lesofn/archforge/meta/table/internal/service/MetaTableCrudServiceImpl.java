package com.lesofn.archforge.meta.table.internal.service;

import static com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode.META_QUERY_PARAM_INVALID;
import static com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode.META_TABLE_NOT_EXISTS;

import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.dto.ImportResponse;
import com.lesofn.archforge.meta.table.api.dto.MetaDataQuery;
import com.lesofn.archforge.meta.table.api.dto.MetaPageResponse;
import com.lesofn.archforge.meta.table.api.enums.MetaDataFormat;
import com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry.TableSnapshot;
import com.lesofn.archforge.meta.table.api.service.MetaTableCrudService;
import com.lesofn.archforge.meta.table.internal.datascope.MetaDataScopeFilter;
import com.lesofn.archforge.meta.table.internal.util.SqlIdentifier;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableValidator;
import java.io.InputStream;
import java.io.OutputStream;
import java.sql.Array;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.postgresql.util.PGobject;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 元表格行数据通用 CRUD 服务实现。
 */
@Service
@RequiredArgsConstructor
public class MetaTableCrudServiceImpl implements MetaTableCrudService {

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final MetaDefinitionRegistry registry;
    private final MetaTableValidator validator;
    private final MetaTableDataInserter inserter;
    private final MetaTableDataExporter exporter;
    private final MetaTableDataImporter importer;
    private final MetaDataScopeFilter dataScopeFilter;

    @Override
    @Transactional
    public Long insert(String tableCode, Map<String, Object> row, Long currentUid) {
        TableSnapshot definition = load(tableCode);
        MetaTable table = definition.table();
        List<MetaColumn> columns = definition.columns();
        requireWritable(table);
        Map<String, Object> effectiveRow = defaultOwnerValue(columns, row, currentUid);
        validator.validateInsertWithDefaults(row, effectiveRow, columns);
        dataScopeFilter.checkRowInScope(columns, effectiveRow);
        try {
            return inserter.insert(table, columns, effectiveRow, currentUid);
        } catch (DuplicateKeyException e) {
            throw UniqueViolations.toValidationError(e, table.physicalTableName(), columns);
        }
    }

    @Override
    @Transactional
    @SuppressWarnings("java:S2077") // Table/column identifiers strictly validated & quoted via SqlIdentifier.quote; all values bound via named params.
    public Boolean update(String tableCode, Long dataId, Map<String, Object> row, Long currentUid) {
        TableSnapshot definition = load(tableCode);
        MetaTable table = definition.table();
        List<MetaColumn> columns = definition.columns();
        requireWritable(table);
        validator.validateValues(row, columns, false);
        dataScopeFilter.checkUpdatedRow(columns, row);

        String physicalName = SqlIdentifier.quote(table.physicalTableName());
        MapSqlParameterSource params = new MapSqlParameterSource();
        params.addValue("id", dataId);
        params.addValue("updaterId", currentUid);
        params.addValue("updateTime", java.time.LocalDateTime.now(ZoneId.systemDefault()));

        List<String> sets = new ArrayList<>();
        sets.add(SqlIdentifier.quote("updater_id") + " = :updaterId");
        sets.add(SqlIdentifier.quote("update_time") + " = :updateTime");

        appendUpdateColumns(columns, row, sets, params);

        String sql = String.format(
                "UPDATE %s main SET %s WHERE main.id = :id AND main.deleted = 0%s",
                physicalName,
                String.join(", ", sets),
                dataScopeFilter.buildClause(columns, "main", params));

        try {
            return jdbcTemplate.update(sql, params) > 0;
        } catch (DuplicateKeyException e) {
            throw UniqueViolations.toValidationError(e, table.physicalTableName(), columns);
        }
    }

    @Override
    @Transactional
    public Boolean softDelete(String tableCode, Long dataId, Long currentUid) {
        TableSnapshot definition = load(tableCode);
        MetaTable table = definition.table();
        List<MetaColumn> columns = definition.columns();
        requireWritable(table);
        String physicalName = SqlIdentifier.quote(table.physicalTableName());
        MapSqlParameterSource params = new MapSqlParameterSource();
        params.addValue("id", dataId);
        params.addValue("deleted", 1);
        params.addValue("updaterId", currentUid);
        params.addValue("updateTime", java.time.LocalDateTime.now(ZoneId.systemDefault()));

        String sql = String.format(
                "UPDATE %s main SET deleted = :deleted, updater_id = :updaterId, update_time = :updateTime " +
                        "WHERE main.id = :id AND main.deleted = 0%s",
                physicalName,
                dataScopeFilter.buildClause(columns, "main", params));

        int rows = jdbcTemplate.update(sql, params);
        return rows > 0;
    }

    @Override
    public MetaPageResponse<Map<String, Object>> list(String tableCode, MetaDataQuery query) {
        TableSnapshot definition = load(tableCode);
        MetaTable table = definition.table();
        List<MetaColumn> columns = definition.columns();

        String physicalName = SqlIdentifier.quote(table.physicalTableName());
        String mainAlias = "main";
        List<String> selectColumns = ReferenceDisplayBuilder.buildSelectColumns(columns, mainAlias);

        MapSqlParameterSource params = new MapSqlParameterSource();
        MetaTableQueryFilters.FilterCondition filter = MetaTableQueryFilters.build(validator, columns, query.filters(),
                mainAlias);
        params.addValues(filter.params().getValues());
        String scopeClause = dataScopeFilter.buildClause(columns, mainAlias, params);
        List<String> joins = referenceJoins(columns, mainAlias, params);

        String fromClause = " FROM " + physicalName + " " + mainAlias + " " + String.join(" ", joins);
        long total = -1L;
        if (!query.skipCount()) {
            String countSql = "SELECT COUNT(*)" + fromClause + " WHERE " + mainAlias + ".deleted = 0" + filter.sql() +
                    scopeClause;
            Long count = jdbcTemplate.queryForObject(countSql, params, Long.class);
            total = count == null ? 0L : count;
        }

        int currentPage = Math.max(query.currentPage(), 1);
        int pageSize = Math.max(query.pageSize(), 1);
        int offset = (currentPage - 1) * pageSize;
        params.addValue("limit", pageSize);
        params.addValue("offset", offset);

        String orderClause = buildOrderClause(columns, mainAlias, query.orderBy(), query.orderDir());
        String querySql = "SELECT " + String.join(", ", selectColumns) + fromClause + " WHERE " + mainAlias +
                ".deleted = 0" + filter.sql() + scopeClause + " ORDER BY " + orderClause + " LIMIT :limit OFFSET :offset";

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(querySql, params);
        List<Map<String, Object>> converted = rows.stream().map(this::convertRow).toList();

        return MetaPageResponse.of(converted, total, pageSize, currentPage);
    }

    private static final Set<String> AUDIT_ORDER_COLUMNS = Set.of("id", "creator_id", "create_time", "updater_id",
            "update_time");

    private String buildOrderClause(List<MetaColumn> columns, String mainAlias, @Nullable String orderBy,
            @Nullable String orderDir) {
        String direction = resolveOrderDirection(orderDir);
        String column = orderBy == null || orderBy.isBlank() ? "id" : orderBy;
        Set<String> allowed = new HashSet<>(AUDIT_ORDER_COLUMNS);
        for (MetaColumn metaColumn : columns) {
            if (!metaColumn.isHiddenColumn()) {
                allowed.add(metaColumn.getColumnCode());
            }
        }
        if (!allowed.contains(column)) {
            throw new MetaTableException(META_QUERY_PARAM_INVALID, "排序字段不允许: " + orderBy);
        }
        return mainAlias + "." + SqlIdentifier.quote(column) + " " + direction;
    }

    private String resolveOrderDirection(@Nullable String orderDir) {
        if (orderDir == null || orderDir.isBlank()) {
            return "DESC";
        }
        if ("ASC".equalsIgnoreCase(orderDir.trim())) {
            return "ASC";
        }
        if ("DESC".equalsIgnoreCase(orderDir.trim())) {
            return "DESC";
        }
        throw new MetaTableException(META_QUERY_PARAM_INVALID, "排序方向必须是 ASC 或 DESC: " + orderDir);
    }

    @Override
    public void export(String tableCode, MetaDataFormat format, @Nullable Map<String, Object> filters, OutputStream out) {
        exporter.export(tableCode, format, filters, out);
    }

    @Override
    @Transactional
    public ImportResponse importData(String tableCode, MetaDataFormat format, InputStream in, Long currentUid) {
        requireWritable(load(tableCode).table());
        return importer.importData(tableCode, format, in, currentUid);
    }

    private List<String> referenceJoins(List<MetaColumn> columns, String mainAlias, MapSqlParameterSource params) {
        return ReferenceDisplayBuilder.buildJoins(columns, mainAlias,
                column -> referenceScopeClause(column, params));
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

    private static void requireWritable(MetaTable table) {
        if (table.isManagedTable() && !table.isWriteEnabledColumn()) {
            throw new MetaTableException(MetaTableErrorCode.META_TABLE_READ_ONLY, "该表为纳管的已有业务表；确需通过元表格写入请先显式开启 writeEnabled=true（PATCH /admin/meta-table/{tableCode} " +
                    "或定义 YAML writeEnabled: true）");
        }
    }

    private static Map<String, Object> defaultOwnerValue(List<MetaColumn> columns, Map<String, Object> row,
            @Nullable Long currentUid) {
        if (currentUid == null) {
            return row;
        }
        java.util.Optional<MetaColumn> owner = columns.stream()
                .filter(MetaColumn::isOwnerColumn)
                .min(Comparator.comparing(MetaColumn::getSort, Comparator.nullsLast(Comparator.naturalOrder())));
        if (owner.isEmpty() || row.get(owner.get().getColumnCode()) != null) {
            return row;
        }
        Map<String, Object> copy = new LinkedHashMap<>(row);
        copy.put(owner.get().getColumnCode(), currentUid);
        return copy;
    }

    private void appendUpdateColumns(
            List<MetaColumn> columns,
            Map<String, Object> row,
            List<String> sets,
            MapSqlParameterSource params) {
        for (MetaColumn column : columns) {
            if (!column.isHiddenColumn() && row.containsKey(column.getColumnCode())) {
                Object value = row.get(column.getColumnCode());
                String quoted = SqlIdentifier.quote(column.getColumnCode());
                if (value == null) {
                    sets.add(quoted + " = NULL");
                } else {
                    sets.add(quoted + " = :" + column.getColumnCode());
                    params.addValue(column.getColumnCode(), validator.convertValue(column, value));
                }
            }
        }
    }

    private TableSnapshot load(String tableCode) {
        return registry.find(tableCode)
                .filter(s -> s.table().isEnabled())
                .orElseThrow(() -> new MetaTableException(META_TABLE_NOT_EXISTS));
    }

    private Map<String, Object> convertRow(Map<String, Object> row) {
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            Object value = entry.getValue();
            if (value == null) {
                continue;
            }
            if (value instanceof Timestamp timestamp) {
                entry.setValue(timestamp.toLocalDateTime());
            } else if (value instanceof Date date) {
                entry.setValue(date.toLocalDate());
            } else if (value instanceof OffsetDateTime offsetDateTime) {
                entry.setValue(offsetDateTime.toString());
            } else if (value instanceof UUID uuid) {
                entry.setValue(uuid.toString());
            } else if (value instanceof Array sqlArray) {
                entry.setValue(convertSqlArray(sqlArray));
            } else if (value instanceof PGobject pgObject) {
                entry.setValue(pgObject.getValue());
            }
        }
        return row;
    }

    private List<Object> convertSqlArray(Array sqlArray) {
        try {
            Object array = sqlArray.getArray();
            if (array instanceof Object[] array2) {
                return Arrays.asList(array2);
            }
            return Collections.singletonList(array.toString());
        } catch (SQLException e) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, "读取数组字段失败");
        }
    }
}
