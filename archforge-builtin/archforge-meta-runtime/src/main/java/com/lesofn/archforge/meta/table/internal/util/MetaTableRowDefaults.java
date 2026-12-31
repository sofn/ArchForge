package com.lesofn.archforge.meta.table.internal.util;

import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** Trusted row defaults shared by single inserts and imports. */
public final class MetaTableRowDefaults {

    private MetaTableRowDefaults() {
    }

    public static Optional<MetaColumn> ownerColumn(List<MetaColumn> columns) {
        return columns.stream().filter(MetaColumn::isOwnerColumn)
                .min(Comparator.comparing(MetaColumn::getSort, Comparator.nullsLast(Comparator.naturalOrder())));
    }

    public static Map<String, Object> apply(List<MetaColumn> columns, Map<String, Object> input, @Nullable Long userId) {
        Optional<MetaColumn> owner = ownerColumn(columns);
        if (userId == null || owner.isEmpty() || input.get(owner.get().getColumnCode()) != null) {
            return input;
        }
        Map<String, Object> effective = new LinkedHashMap<>(input);
        effective.put(owner.get().getColumnCode(), userId);
        return effective;
    }
}
