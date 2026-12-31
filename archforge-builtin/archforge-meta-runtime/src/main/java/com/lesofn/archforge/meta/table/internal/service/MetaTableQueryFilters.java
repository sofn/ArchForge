package com.lesofn.archforge.meta.table.internal.service;

import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.meta.table.internal.util.SqlIdentifier;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableValidator;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

/**
 * Shared filter WHERE builder for runtime list and export — one source of truth so exported rows
 * and row-limit counts apply exactly the same filters as the data list. Keys must be registered,
 * non-hidden columns (or their JSON paths); unknown keys are rejected rather than silently ignored.
 */
final class MetaTableQueryFilters {

    private MetaTableQueryFilters() {
    }

    /** {@code sql} starts with {@code " AND "} (or is empty); {@code params} holds all filter parameters. */
    record FilterCondition(String sql, MapSqlParameterSource params) {
    }

    static FilterCondition build(MetaTableValidator validator, List<MetaColumn> columns,
            @Nullable Map<String, Object> filters, String mainAlias) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String sql = buildInto(validator, columns, filters, params, mainAlias);
        return new FilterCondition(sql, params);
    }

    private static String buildInto(MetaTableValidator validator, List<MetaColumn> columns,
            @Nullable Map<String, Object> filters, MapSqlParameterSource params, String mainAlias) {
        if (filters == null || filters.isEmpty()) {
            return "";
        }
        Map<String, MetaColumn> columnMap = columns.stream()
                .collect(Collectors.toMap(MetaColumn::getColumnCode, c -> c, (a, b) -> a));
        StringBuilder sb = new StringBuilder();
        int index = 0;
        for (Map.Entry<String, Object> entry : filters.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            FilterPath filterPath = parseFilterKey(columnMap, key);
            MetaColumn column = filterPath.column();
            if (column.isHiddenColumn()) {
                throw new MetaTableException(MetaTableErrorCode.META_QUERY_PARAM_INVALID, "隐藏字段不允许筛选: " +
                        column.getColumnCode());
            }
            if (!column.isSearchableColumn()) {
                throw new MetaTableException(MetaTableErrorCode.META_QUERY_PARAM_INVALID, "字段不可筛选: " + column.getColumnCode());
            }
            if (value == null || isEmptyFilterValue(value)) {
                continue;
            }
            // never derived from the key: a tab or quote in it would end the parameter name and continue as SQL
            String paramName = "filter_" + index++;
            String jsonPath = filterPath.jsonPath();
            if (jsonPath != null) {
                params.addValue(paramName, escapeLike(value.toString()));
                sb.append(" AND ")
                        .append(buildJsonPathExpression(column, jsonPath, paramName, mainAlias));
            } else if (isRangeSearch(column, value)) {
                appendRangeCondition(validator, sb, column, value, paramName, params, mainAlias);
            } else if (isLikeSearch(column)) {
                params.addValue(paramName, "%" + escapeLike(value.toString()) + "%");
                sb.append(" AND ").append(mainAlias).append(".").append(SqlIdentifier.quote(column.getColumnCode()))
                        .append("::text LIKE :").append(paramName).append(" ESCAPE '!'");
            } else {
                params.addValue(paramName, validator.convertValue(column, value));
                sb.append(" AND ").append(mainAlias).append(".").append(SqlIdentifier.quote(column.getColumnCode()))
                        .append(" = :").append(paramName);
            }
        }
        return sb.toString();
    }

    /** Escapes the LIKE escape character {@code !} and the wildcards {@code %}/{@code _}. */
    static String escapeLike(String raw) {
        return raw.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static FilterPath parseFilterKey(Map<String, MetaColumn> columnMap, String key) {
        int dot = key.indexOf('.');
        if (dot > 0) {
            String columnCode = key.substring(0, dot);
            MetaColumn column = columnMap.get(columnCode);
            String jsonPath = key.substring(dot + 1);
            if (column == null || jsonPath.isEmpty() || List.of(jsonPath.split("\\.", -1)).contains("")) {
                throw unknownKey(key);
            }
            return new FilterPath(column, jsonPath);
        }
        MetaColumn column = columnMap.get(key);
        if (column == null) {
            throw unknownKey(key);
        }
        return new FilterPath(column, null);
    }

    private static MetaTableException unknownKey(String key) {
        return new MetaTableException(MetaTableErrorCode.META_QUERY_PARAM_INVALID, "未知筛选字段: " + key);
    }

    private static boolean isLikeSearch(MetaColumn column) {
        return "LIKE".equalsIgnoreCase(resolveSearchType(column));
    }

    private static String resolveSearchType(MetaColumn column) {
        if (column.getSearchType() != null && !column.getSearchType().isEmpty()) {
            return column.getSearchType().toUpperCase(Locale.ROOT);
        }
        return switch (column.getDataType()) {
            case STRING, TEXT, ENUM, JSON, GEO -> "LIKE";
            default -> "EXACT";
        };
    }

    private static boolean isRangeSearch(MetaColumn column, Object value) {
        if (!"RANGE".equalsIgnoreCase(resolveSearchType(column))) {
            return false;
        }
        return (value instanceof Map<?, ?> map && (map.containsKey("start") || map.containsKey("end"))) ||
                (value instanceof List<?> list && list.size() == 2);
    }

    private static void appendRangeCondition(MetaTableValidator validator, StringBuilder sb, MetaColumn column,
            Object value, String paramName, MapSqlParameterSource params, String mainAlias) {
        Object start = null;
        Object end = null;
        if (value instanceof Map<?, ?> map) {
            start = map.get("start");
            end = map.get("end");
        } else if (value instanceof List<?> list) {
            start = list.get(0);
            end = list.get(1);
        }
        String quoted = mainAlias + "." + SqlIdentifier.quote(column.getColumnCode());
        if (start != null && !isEmptyFilterValue(start)) {
            params.addValue(paramName + "_start", validator.convertValue(column, start));
            sb.append(" AND ").append(quoted).append(" >= :").append(paramName).append("_start");
        }
        if (end != null && !isEmptyFilterValue(end)) {
            params.addValue(paramName + "_end", validator.convertValue(column, end));
            sb.append(" AND ").append(quoted).append(" <= :").append(paramName).append("_end");
        }
    }

    private static boolean isEmptyFilterValue(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof String string) {
            return string.isEmpty();
        }
        if (value instanceof Collection<?> collection) {
            return collection.isEmpty();
        }
        return false;
    }

    private static String buildJsonPathExpression(MetaColumn column, String jsonPath, String paramName,
            String mainAlias) {
        String quoted = mainAlias + "." + SqlIdentifier.quote(column.getColumnCode());
        String[] parts = jsonPath.split("\\.");
        if (parts.length == 1) {
            return quoted + " ->> '" + parts[0].replace("'", "''") + "' LIKE :" + paramName + " ESCAPE '!'";
        }
        return quoted + " #>> ARRAY[" + java.util.Arrays.stream(parts)
                .map(p -> "'" + p.replace("'", "''") + "'")
                .collect(Collectors.joining(", ")) + "] LIKE :" + paramName + " ESCAPE '!'";
    }

    private record FilterPath(MetaColumn column, @Nullable String jsonPath) {
    }
}
