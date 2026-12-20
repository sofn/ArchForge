package com.lesofn.archforge.meta.table.internal.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.api.domain.MetaTableMigration;
import com.lesofn.archforge.meta.table.api.service.MetaTableAdminService;
import com.lesofn.archforge.meta.table.internal.dao.MetaTableMigrationRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MetaTableMigrationExporterImplTest {

    @TempDir
    Path tempDir;

    @Test
    void exportsOnlyAppliedMigrationsAndSupportsLongFlywayVersions() throws Exception {
        MetaTableAdminService adminService = mock(MetaTableAdminService.class);
        MetaTableMigrationRepository repo = mock(MetaTableMigrationRepository.class);
        MetaTableMigrationExporterImpl exporter = new MetaTableMigrationExporterImpl(adminService, repo);

        MetaTable table = new MetaTable();
        table.setId(10L);
        table.setTableCode("customer_order");

        MetaTableMigration applied = new MetaTableMigration();
        applied.setVersion(1);
        applied.setChangeType("ADD_COLUMN");
        applied.setColumnCode("amount");
        applied.setDdlSql("ALTER TABLE \"meta_customer_order\" ADD COLUMN \"amount\" bigint");
        applied.setStatus("APPLIED");

        MetaTableMigration failed = new MetaTableMigration();
        failed.setVersion(2);
        failed.setChangeType("ADD_COLUMN");
        failed.setColumnCode("broken");
        failed.setDdlSql("ALTER TABLE \"meta_customer_order\" ADD COLUMN \"broken\" invalid_type");
        failed.setStatus("FAILED");

        when(adminService.findById(10L)).thenReturn(table);
        when(repo.findByTableIdAndDeletedFalseOrderByVersionAsc(10L)).thenReturn(List.of(applied, failed));

        Files.writeString(tempDir.resolve("V2026122001__existing.sql"), "-- timestamp version\n");

        Path exported = exporter.export(10L, tempDir);
        assertThat(exported.getFileName().toString()).isEqualTo("V2026122002__meta_customer_order_schema.sql");
        String sql = Files.readString(exported);
        assertThat(sql).contains("ADD COLUMN \"amount\"");
        assertThat(sql).doesNotContain("broken");
    }

    @Test
    void rejectsTableCodeEscapingOutputDirectory() {
        MetaTableAdminService adminService = mock(MetaTableAdminService.class);
        MetaTableMigrationRepository repo = mock(MetaTableMigrationRepository.class);
        MetaTableMigrationExporterImpl exporter = new MetaTableMigrationExporterImpl(adminService, repo);

        MetaTable table = new MetaTable();
        table.setId(11L);
        table.setTableCode("../../escape");

        when(adminService.findById(11L)).thenReturn(table);
        when(repo.findByTableIdAndDeletedFalseOrderByVersionAsc(11L)).thenReturn(List.of());

        assertThatThrownBy(() -> exporter.export(11L, tempDir))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("escapes output directory");
    }
}
