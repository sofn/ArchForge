package com.lesofn.archforge.meta.table.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.meta.table.internal.dao.MetaColumnRepository;
import com.lesofn.archforge.meta.table.internal.dao.MetaTableRepository;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.service.MetaDefinitionRegistry.TableSnapshot;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableReferencePolicy;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableValidator;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pass-through before {@code pin()}, frozen immutable view after (P3-4-3 F3). */
class MetaDefinitionRegistryImplTest {

    private MetaTableRepository tableRepository;
    private MetaColumnRepository columnRepository;
    private MetaDefinitionRegistryImpl registry;

    @BeforeEach
    void setUp() {
        tableRepository = mock(MetaTableRepository.class);
        columnRepository = mock(MetaColumnRepository.class);
        registry = new MetaDefinitionRegistryImpl(tableRepository, columnRepository);
        MetaTable orders = table(1L, "orders");
        when(tableRepository.findByTableCodeAndDeletedFalse("orders")).thenReturn(Optional.of(orders));
        when(tableRepository.findAllByDeletedFalse()).thenReturn(List.of(orders));
        when(tableRepository.countByDeletedFalse()).thenReturn(1L);
        when(columnRepository.findByTableIdAndDeletedFalseOrderBySortAsc(1L)).thenReturn(List.of(column("name")));
    }

    @Test
    void unpinnedLookupsReadTheRepositoriesEveryTime() {
        TableSnapshot snapshot = registry.find("orders").orElseThrow();
        registry.find("orders");

        assertEquals("orders", snapshot.table().getTableCode());
        assertEquals("name", snapshot.columns().get(0).getColumnCode());
        verify(tableRepository, times(2)).findByTableCodeAndDeletedFalse("orders");
        assertEquals(1L, registry.count());
        assertTrue(registry.find("missing").isEmpty());
    }

    @Test
    void pinnedViewIsFrozenAndNeverTouchesTheRepositories() {
        registry.pin();
        // The mirror changes after pinning — the pinned instance must not see it.
        when(tableRepository.findByTableCodeAndDeletedFalse("orders")).thenReturn(Optional.empty());
        when(tableRepository.countByDeletedFalse()).thenReturn(0L);

        TableSnapshot snapshot = registry.find("orders").orElseThrow();

        assertEquals(List.of("name"), snapshot.columns().stream().map(MetaColumn::getColumnCode).toList());
        assertEquals(1L, registry.count());
        assertTrue(registry.find("missing").isEmpty());
        verify(tableRepository, never()).findByTableCodeAndDeletedFalse("orders");
        assertThrows(UnsupportedOperationException.class, () -> snapshot.columns().add(column("x")));
    }

    @Test
    void pinnedListFiltersDisabledTablesAndPaginatesInStableOrder() {
        MetaTable alpha = table(2L, "alpha");
        MetaTable disabled = table(3L, "disabled");
        disabled.setStatus(0);
        MetaTable deleted = table(4L, "deleted");
        deleted.setDeleted(true);
        when(tableRepository.findAllByDeletedFalse()).thenReturn(List.of(table(1L, "orders"), disabled, deleted, alpha));
        registry.pin();
        assertEquals(List.of("alpha"), registry.listEnabled(null, PageRequest.of(0, 1)).getContent().stream()
                .map(MetaTable::getTableCode).toList());
        assertEquals(2, registry.listEnabled(null, PageRequest.of(0, 1)).getTotalElements());
        assertEquals(List.of("orders"), registry.listEnabled("ORD", PageRequest.of(0, 10)).getContent().stream()
                .map(MetaTable::getTableCode).toList());
        assertTrue(registry.listEnabled(null, PageRequest.of(9, 10)).isEmpty());
        verify(tableRepository, never()).findByTableCodeAndDeletedFalse("orders");
    }

    @Test
    void disabledTablesAreInvisibleToFindAndFindByPhysicalTable() {
        MetaTable disabled = table(9L, "disabled");
        disabled.setTablePrefix("meta_");
        disabled.setStatus(0);
        when(tableRepository.findByTableCodeAndDeletedFalse("disabled")).thenReturn(Optional.of(disabled));
        when(tableRepository.findAllByDeletedFalse()).thenReturn(List.of(disabled));
        when(columnRepository.findByTableIdAndDeletedFalseOrderBySortAsc(9L)).thenReturn(List.of());

        assertTrue(registry.find("disabled").isEmpty());
        assertTrue(registry.findByPhysicalTable("meta_disabled").isEmpty());

        registry.pin();
        assertTrue(registry.find("disabled").isEmpty());
        assertTrue(registry.findByPhysicalTable("meta_disabled").isEmpty());
    }

    @Test
    void findByPhysicalTableMatchesPrefixAndCode() {
        MetaTable orders = table(1L, "orders");
        orders.setTablePrefix("meta_");
        when(tableRepository.findAllByDeletedFalse()).thenReturn(List.of(orders));

        assertTrue(registry.findByPhysicalTable("meta_orders").isPresent());
        assertTrue(registry.findByPhysicalTable("other_orders").isEmpty());
    }

    @Test
    void pinnedReferenceValidationAndJoinsNeverReadDefinitionRepositories() {
        registry.pin();
        org.mockito.Mockito.clearInvocations(tableRepository, columnRepository);
        org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc = mock(
                org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate.class);
        com.lesofn.archforge.meta.table.internal.datascope.MetaDataScopeFilter scope = mock(
                com.lesofn.archforge.meta.table.internal.datascope.MetaDataScopeFilter.class);
        when(scope.buildClause(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString())).thenReturn("");
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(org.springframework.jdbc.core.namedparam.SqlParameterSource.class),
                org.mockito.ArgumentMatchers.eq(Integer.class))).thenReturn(1);
        MetaTableReferencePolicy policy = new MetaTableReferencePolicy(registry, jdbc, scope);
        MetaColumn ref = column("order_id");
        ref.setDataType(MetaColumnType.REFERENCE);
        ref.setReferenceTable("meta_orders");
        ref.setReferenceColumn("id");
        ref.setDisplayExpression("ref.name");

        new MetaTableValidator(policy).validateReferenceValue(ref, 1L);
        assertEquals("", policy.joinScope(ref, "ref_order_id",
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource()));

        org.mockito.Mockito.verifyNoInteractions(tableRepository, columnRepository);
    }

    private static MetaTable table(long id, String code) {
        MetaTable table = new MetaTable();
        table.setId(id);
        table.setTableCode(code);
        table.setTableName(code);
        table.setStatus(1);
        return table;
    }

    private static MetaColumn column(String code) {
        MetaColumn column = new MetaColumn();
        column.setColumnCode(code);
        column.setColumnName(code);
        column.setDataType(MetaColumnType.STRING);
        return column;
    }
}
