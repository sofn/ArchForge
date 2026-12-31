package com.lesofn.archforge.cli.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.lesofn.archforge.cli.config.DbPasswordResolver;
import com.lesofn.archforge.cli.proc.RecordingProcessRunner;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FlywayMigrationTest {

    @TempDir
    Path root;

    @Test
    void runsTheAggregateTaskWithResolvedCredentials() throws Exception {
        Files.writeString(root.resolve(".env"), "DB_PASSWORD=from-dot-env\nDB_USERNAME=app_user\n");
        RecordingProcessRunner runner = RecordingProcessRunner.succeeding();

        int code = FlywayMigration.run(runner, root);

        assertEquals(0, code);
        RecordingProcessRunner.Call call = runner.calls.get(0);
        assertTrue(call.command().contains(FlywayMigration.GRADLE_TASK), call.command().toString());
        // the process environment wins over .env in the resolver — assert against what it resolves, not a literal
        assertEquals(DbPasswordResolver.resolve(root, null).value(), call.env().get("DB_PASSWORD"));
        assertEquals(DbPasswordResolver.resolveDbUsername(root), call.env().get("DB_USERNAME"));
    }

    @Test
    void gradleFailureIsPropagated() {
        RecordingProcessRunner runner = new RecordingProcessRunner(cmd -> true, 7);

        assertEquals(7, FlywayMigration.run(runner, root));
    }

    @Test
    void previewIsOfflineRootFirstAndUsesIndependentModuleHistoryTables() throws Exception {
        Files.createDirectory(root.resolve("archforge-server-admin"));
        Path shared = root.resolve("archforge-common/archforge-common-jpa/src/main/resources/db/migration/__root");
        Path alpha = root.resolve("archforge-module-alpha/src/main/resources/db/migration/alpha");
        Path beta = root.resolve("archforge-module-beta/src/main/resources/db/migration/beta-item");
        for (Path folder : List.of(shared, beta, alpha)) {
            Files.createDirectories(folder);
            Files.writeString(folder.resolve("V1__initial.sql"), "CREATE TABLE example (id bigint);");
        }
        Files.writeString(root.resolve(".env"), "DB_PASSWORD=must-not-be-read\n");

        FlywayMigration.Preview plan = FlywayMigration.preview(root);

        assertEquals(List.of("__root", "alpha", "beta-item"), plan.modules().stream().map(FlywayMigration.ModulePlan::module)
                .toList());
        assertEquals(List.of("flyway_schema_history", "flyway_schema_history_alpha", "flyway_schema_history_beta_item"),
                plan.modules().stream().map(FlywayMigration.ModulePlan::historyTable).toList());
        assertFalse(plan.appliedStateKnown());
        assertEquals(FlywayMigration.GRADLE_TASK, plan.gradleTask());
        assertTrue(plan.modules().stream().allMatch(module -> module.migrations().size() == 1));
        assertEquals("DB_PASSWORD=must-not-be-read\n", Files.readString(root.resolve(".env")));
        assertFalse(Files.exists(root.resolve("build")), "preview must not launch Gradle");
    }
}
