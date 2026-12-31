package com.lesofn.archforge.meta.table.internal.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import org.jspecify.annotations.Nullable;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.ddl.ColumnTypeResolver;
import java.util.List;
import org.junit.jupiter.api.Test;

class SchemaDiffEngineTest {

    private final ColumnTypeResolver resolver = new ColumnTypeResolver();
    private final SchemaDiffEngine engine = new SchemaDiffEngine(resolver);

    @Test
    void idLessExistingColumnsMatchByCodeWithoutDropOrAdd() {
        MetaColumn oldCol = column("title", MetaColumnType.STRING, 50);
        oldCol.setId(101L);
        MetaColumn detached = column("title", MetaColumnType.STRING, 50);
        detached.setId(null);
        detached.setColumnName("新标题");
        MetaColumn added = column("extra", MetaColumnType.STRING, 50);
        added.setId(null);

        List<SchemaChange> changes = engine.diff(table(), List.of(oldCol), List.of(detached, added));

        assertEquals(1, changes.size(), changes.toString());
        assertEquals(SchemaChangeType.ADD_COLUMN, changes.get(0).getType());
        assertEquals(Long.valueOf(101L), detached.getId());
    }

    @Test
    void shouldDetectAddedColumn() {
        MetaColumn oldCol = column("old", MetaColumnType.STRING, 50);
        MetaColumn newCol = column("new", MetaColumnType.STRING, 50);
        newCol.setId(null);

        List<SchemaChange> changes = engine.diff(table(), List.of(oldCol), List.of(oldCol, newCol));

        assertEquals(1, changes.size());
        assertEquals(SchemaChangeType.ADD_COLUMN, changes.get(0).getType());
        assertEquals("new", changes.get(0).getNewColumn().getColumnCode());
    }

    @Test
    void addingScopeAndReferenceColumnsCreatesAutomaticIndexes() {
        MetaColumn owner = column("owner_id", MetaColumnType.INTEGER, null);
        owner.setOwnerColumn(true);
        MetaColumn dept = column("dept_id", MetaColumnType.INTEGER, null);
        dept.setTenantColumn(true);
        MetaColumn ref = column("ref_id", MetaColumnType.REFERENCE, null);
        List<MetaColumn> added = List.of(owner, dept, ref);
        added.forEach(c -> c.setId(null));

        List<SchemaChange> changes = engine.diff(table(), List.of(), added);

        assertEquals(3, changes.stream().filter(c -> c.getType() == SchemaChangeType.ALTER_INDEX).count());
        String sql = new com.lesofn.archforge.meta.table.internal.ddl.AlterTableDdlGenerator(resolver)
                .generate(table(), changes).stream().flatMap(c -> c.sqls().stream())
                .collect(java.util.stream.Collectors.joining("\n"));
        for (MetaColumn c : added) {
            assertTrue(sql.contains("CREATE INDEX IF NOT EXISTS \"idx_meta_demo_" + c.getColumnCode() + "\""), sql);
        }
    }

    @Test
    void uncheckingExplicitIndexRetainsAnAutomaticIndex() {
        for (String flag : List.of("owner", "dept", "reference")) {
            MetaColumn old = column("anchor", MetaColumnType.INTEGER, null);
            old.setOwnerColumn("owner".equals(flag));
            old.setTenantColumn("dept".equals(flag));
            if ("reference".equals(flag)) {
                old.setDataType(MetaColumnType.REFERENCE);
            }
            old.setIndex(true);
            MetaColumn next = new MetaColumn();
            org.springframework.beans.BeanUtils.copyProperties(old, next);
            next.setIndex(false);

            assertTrue(engine.diff(table(), List.of(old), List.of(next)).isEmpty(), flag);
        }
    }

    @Test
    void shouldDetectDroppedColumn() {
        MetaColumn oldCol = column("old", MetaColumnType.STRING, 50);
        MetaColumn newCol = column("new", MetaColumnType.STRING, 50);

        List<SchemaChange> changes = engine.diff(table(), List.of(oldCol, newCol), List.of(newCol));

        assertEquals(1, changes.size());
        assertEquals(SchemaChangeType.DROP_COLUMN, changes.get(0).getType());
    }

    @Test
    void shouldDetectIndexGroupChange() {
        MetaColumn oldA = column("a", MetaColumnType.STRING, 50);
        oldA.setIndex(true);
        oldA.setIndexGroup("group1");
        oldA.setSort(1);

        MetaColumn oldB = column("b", MetaColumnType.STRING, 50);
        oldB.setIndex(true);
        oldB.setIndexGroup("group1");
        oldB.setSort(2);

        MetaColumn newA = column("a", MetaColumnType.STRING, 50);
        newA.setIndex(true);
        newA.setIndexGroup("group1");
        newA.setSort(1);
        newA.setIndexType("GIN");

        MetaColumn newB = column("b", MetaColumnType.STRING, 50);
        newB.setIndex(true);
        newB.setIndexGroup("group1");
        newB.setSort(2);
        newB.setIndexType("GIN");

        List<SchemaChange> changes = engine.diff(table(), List.of(oldA, oldB), List.of(newA, newB));

        assertEquals(1, changes.size());
        SchemaChange indexChange = changes.get(0);
        assertEquals(SchemaChangeType.ALTER_INDEX, indexChange.getType());
        assertEquals("GIN", indexChange.getNewIndexType());
    }

    @Test
    void shouldDetectArrayElementTypeChange() {
        MetaColumn oldCol = column("tags", MetaColumnType.ARRAY, null);
        oldCol.setArrayElementType("STRING");
        MetaColumn newCol = column("tags", MetaColumnType.ARRAY, null);
        newCol.setArrayElementType("INTEGER");

        List<SchemaChange> changes = engine.diff(table(), List.of(oldCol), List.of(newCol));

        assertEquals(1, changes.size());
        assertEquals(SchemaChangeType.ALTER_TYPE, changes.get(0).getType());
        assertTrue(changes.get(0).getNewType().contains("BIGINT"));
    }

    private MetaTable table() {
        MetaTable table = new MetaTable();
        table.setTableCode("demo");
        table.setTablePrefix("meta_");
        return table;
    }

    private MetaColumn column(String code, MetaColumnType type, @Nullable Integer length) {
        MetaColumn column = new MetaColumn();
        column.setId(1L + code.hashCode());
        column.setColumnCode(code);
        column.setColumnName(code);
        column.setDataType(type);
        column.setLength(length);
        return column;
    }

    @Test
    void compositeUniqueIndexHonorsAnyUniqueMemberAndDropRunsBeforeRename() {
        MetaTable table = new MetaTable();
        table.setTableCode("t_idx");

        MetaColumn col1 = column("a", MetaColumnType.STRING, 50);
        col1.setId(null);
        col1.setIndex(true);
        col1.setUnique(false);
        col1.setIndexGroup("grp");
        col1.setSort(1);

        MetaColumn col2 = column("b", MetaColumnType.STRING, 50);
        col2.setId(null);
        col2.setIndex(true);
        col2.setUnique(true);
        col2.setIndexGroup("grp");
        col2.setSort(2);

        List<SchemaChange> idxChanges = engine.diff(table, List.of(), List.of(col1, col2));
        SchemaChange idxChange = idxChanges.stream()
                .filter(c -> c.getType() == SchemaChangeType.ALTER_INDEX)
                .findFirst()
                .orElseThrow();
        assertEquals(true, idxChange.getNewUnique(), "composite index with any unique member must stay unique");

        // Dropping b while renaming a -> b must emit DROP before RENAME
        MetaColumn oldA = column("a", MetaColumnType.STRING, 50);
        oldA.setId(1L);
        MetaColumn oldB = column("b", MetaColumnType.STRING, 50);
        oldB.setId(2L);
        MetaColumn renamedA = column("b", MetaColumnType.STRING, 50);
        renamedA.setId(1L);
        List<SchemaChange> dropRename = engine.diff(table, List.of(oldA, oldB), List.of(renamedA));
        assertEquals(SchemaChangeType.DROP_COLUMN, dropRename.get(0).getType());
        assertEquals(SchemaChangeType.RENAME_COLUMN, dropRename.get(1).getType());

        // Equivalent default VARCHAR length (null vs 255) must not emit spurious ALTER_TYPE
        MetaColumn implicitLen = column("note", MetaColumnType.STRING, null);
        implicitLen.setId(1L);
        MetaColumn explicitLen = column("note", MetaColumnType.STRING, 255);
        explicitLen.setId(1L);
        assertTrue(engine.diff(table, List.of(implicitLen), List.of(explicitLen)).isEmpty());
    }
}
