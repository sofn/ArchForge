package com.lesofn.archforge.meta.table.internal.validator;

import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.errors.MetaTableErrorCode;
import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry;
import com.lesofn.archforge.meta.table.internal.datascope.MetaDataScopeFilter;
import com.lesofn.archforge.meta.table.internal.util.DisplayExpression;
import com.lesofn.archforge.meta.table.internal.util.SqlIdentifier;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Registry-backed reference targets and the caller's target-row visibility policy. */
@Component
public class MetaTableReferencePolicy {

    public record ReferenceTarget(String physicalTable, String referenceColumn, List<MetaColumn> columns) {
    }

    private final MetaDefinitionRegistry registry;
    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final MetaDataScopeFilter dataScopeFilter;

    public MetaTableReferencePolicy(MetaDefinitionRegistry registry,
            @Qualifier("metaTableJdbcTemplate") NamedParameterJdbcTemplate jdbcTemplate,
            MetaDataScopeFilter dataScopeFilter) {
        this.registry = registry;
        this.jdbcTemplate = jdbcTemplate;
        this.dataScopeFilter = dataScopeFilter;
    }

    /** Resolve once per reference column during an import; an absent target also remains cached. */
    public Optional<ReferenceTarget> resolve(MetaColumn column) {
        String table = column.getReferenceTable();
        String referenceColumn = column.getReferenceColumn();
        if (table == null || referenceColumn == null || SqlIdentifier.isPlatformTableName(table)) {
            return Optional.empty();
        }
        try {
            SqlIdentifier.quote(table);
            SqlIdentifier.quote(referenceColumn);
        } catch (MetaTableException e) {
            return Optional.empty();
        }
        return registry.findByPhysicalTable(table).filter(target -> target.table().isEnabled())
                .map(target -> new ReferenceTarget(table, referenceColumn, target.columns()));
    }

    public void validate(MetaColumn column, long id, Optional<ReferenceTarget> resolved) {
        ReferenceTarget target = resolved.orElseThrow(
                () -> new MetaTableException(MetaTableErrorCode.META_REFERENCE_CONFIG_INVALID, column.getColumnName() +
                        " 关联目标未登记、未启用或配置非法: " + column.getReferenceTable()));
        MapSqlParameterSource params = new MapSqlParameterSource("id", id);
        String scope = dataScopeFilter.buildClause(target.columns(), "ref", params, "refds_");
        String sql = "SELECT COUNT(*) FROM " + SqlIdentifier.quote(target.physicalTable()) + " ref WHERE ref." +
                SqlIdentifier.quote(target.referenceColumn()) + " = :id AND ref.deleted = 0" + scope;
        Integer count = jdbcTemplate.queryForObject(sql, params, Integer.class);
        if (count == null || count == 0) {
            throw new MetaTableException(MetaTableErrorCode.META_COLUMN_VALUE_INVALID, column.getColumnName() +
                    " 引用的记录不存在、已删除或不在数据范围内: " + id);
        }
    }

    public String joinScope(MetaColumn column, String alias, MapSqlParameterSource params) {
        return resolve(column).filter(target -> !referencesHiddenColumn(column, target.columns()))
                .map(target -> dataScopeFilter.buildClause(target.columns(), alias, params,
                        "dsr_" + column.getColumnCode() + "_"))
                .orElse(" AND 1 = 0");
    }

    /** Hidden target values cannot be disclosed through a reference display expression. */
    public static boolean referencesHiddenColumn(MetaColumn column, List<MetaColumn> targetColumns) {
        String expression = column.getDisplayExpression();
        if (expression == null || expression.isBlank()) {
            return false;
        }
        try {
            Set<String> referenced = DisplayExpression.referencedColumns(expression);
            return targetColumns.stream().anyMatch(c -> c.isHiddenColumn() && referenced.contains(c.getColumnCode()));
        } catch (MetaTableException e) {
            return true;
        }
    }
}
