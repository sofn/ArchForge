package com.lesofn.archforge.meta.table.internal.ddl;

import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;

/** Effective index configuration shared by table creation and schema evolution. */
public final class MetaTableIndexRules {

    private MetaTableIndexRules() {
    }

    public static boolean enabled(MetaColumn column) {
        boolean singleColumn = column.getIndexGroup() == null || column.getIndexGroup().isEmpty();
        return explicit(column) || (singleColumn && (column.isOwnerColumn() || column.isTenantColumn() ||
                column.getDataType() == MetaColumnType.REFERENCE));
    }

    public static String type(MetaColumn column) {
        String configured = column.getIndexType();
        return !explicit(column) || configured == null || configured.isEmpty() ? "BTREE" : configured;
    }

    private static boolean explicit(MetaColumn column) {
        return Boolean.TRUE.equals(column.getUnique()) || Boolean.TRUE.equals(column.getIndex());
    }
}
