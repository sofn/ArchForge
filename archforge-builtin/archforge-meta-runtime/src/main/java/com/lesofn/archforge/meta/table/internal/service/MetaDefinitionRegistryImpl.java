package com.lesofn.archforge.meta.table.internal.service;

import com.lesofn.archforge.meta.table.internal.dao.MetaColumnRepository;
import com.lesofn.archforge.meta.table.internal.dao.MetaTableRepository;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Locale;
import java.util.Comparator;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link MetaDefinitionRegistry}: repository pass-through until pinned, then an immutable snapshot. */
@Service
@RequiredArgsConstructor
public class MetaDefinitionRegistryImpl implements MetaDefinitionRegistry {

    private final MetaTableRepository tableRepository;
    private final MetaColumnRepository columnRepository;

    /** Null until {@link #pin()}; then replaced wholesale, never mutated. */
    private volatile @Nullable Map<String, TableSnapshot> pinned;

    @Override
    @Transactional(readOnly = true)
    public Optional<TableSnapshot> find(String tableCode) {
        Map<String, TableSnapshot> view = pinned;
        if (view != null) {
            return Optional.ofNullable(view.get(tableCode)).filter(s -> s.table().isEnabled());
        }
        return tableRepository.findByTableCodeAndDeletedFalse(tableCode)
                .filter(MetaTable::isEnabled)
                .map(this::snapshot);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TableSnapshot> findByPhysicalTable(String physicalName) {
        Map<String, TableSnapshot> view = pinned;
        if (view != null) {
            return view.values().stream()
                    .filter(s -> s.table().isEnabled() && !Boolean.TRUE.equals(s.table().getDeleted()))
                    .filter(s -> physicalName.equals(s.table().physicalTableName()))
                    .sorted(Comparator.comparing(s -> s.table().getTableCode()))
                    .findFirst();
        }
        return tableRepository.findAllByDeletedFalse().stream()
                .filter(t -> t.isEnabled() && physicalName.equals(t.physicalTableName()))
                .sorted(Comparator.comparing(MetaTable::getTableCode))
                .findFirst()
                .map(this::snapshot);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<MetaTable> listEnabled(@Nullable String keyword, Pageable pageable) {
        String needle = Objects.requireNonNullElse(keyword, "").trim().toLowerCase(Locale.ROOT);
        Map<String, TableSnapshot> view = pinned;
        if (view != null) {
            List<MetaTable> tables = view.values().stream().map(TableSnapshot::table)
                    .filter(table -> !Boolean.TRUE.equals(table.getDeleted()))
                    .filter(MetaTable::isEnabled)
                    .filter(table -> needle.isEmpty() || table.getTableCode().toLowerCase(Locale.ROOT).contains(needle) ||
                            Objects.requireNonNullElse(table.getTableName(), "").toLowerCase(Locale.ROOT).contains(needle))
                    .sorted(Comparator.comparing(MetaTable::getTableCode)).toList();
            int from = (int) Math.min(pageable.getOffset(), tables.size());
            int to = (int) Math.min((long) from + pageable.getPageSize(), tables.size());
            return new PageImpl<>(tables.subList(from, to), pageable, tables.size());
        }
        String pattern = "%" + needle.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        Specification<MetaTable> spec = (root, query, cb) -> cb.and(
                cb.isFalse(root.get("deleted")), cb.equal(root.get("status"), 1),
                cb.or(cb.like(cb.lower(root.get("tableCode")), pattern, '\\'),
                        cb.like(cb.lower(root.get("tableName")), pattern, '\\')));
        return tableRepository.findAll(spec, pageable);
    }

    @Override
    public long count() {
        Map<String, TableSnapshot> view = pinned;
        return view != null ? view.size() : tableRepository.countByDeletedFalse();
    }

    @Override
    @Transactional(readOnly = true)
    public void pin() {
        Map<String, TableSnapshot> view = new HashMap<>();
        for (MetaTable table : tableRepository.findAllByDeletedFalse()) {
            view.put(table.getTableCode(), snapshot(table));
        }
        pinned = Map.copyOf(view);
    }

    private TableSnapshot snapshot(MetaTable table) {
        return new TableSnapshot(table, List.copyOf(
                columnRepository.findByTableIdAndDeletedFalseOrderBySortAsc(Objects.requireNonNull(table.getId()))));
    }
}
