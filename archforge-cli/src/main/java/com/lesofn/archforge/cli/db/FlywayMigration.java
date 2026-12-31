package com.lesofn.archforge.cli.db;

import com.lesofn.archforge.cli.config.DbPasswordResolver;
import com.lesofn.archforge.cli.proc.ProcessRunner;
import java.nio.file.Path;
import java.nio.file.Files;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * The single place where the CLI runs the dev-time Flyway migration through Gradle.
 *
 * <p>
 * Two things every caller used to get wrong: the aggregate task has to be module-aware (the flat
 * {@code flywayMigrate} collides {@code __root/V1} with {@code cms/V1}), and Gradle needs the database
 * credentials (it falls back to the literal password {@code archforge} otherwise, which fails against a
 * database whose password {@code init} just generated).
 */
public final class FlywayMigration {

    /** {@code __root} first, then every module with its own history table — what the app does at startup. */
    public static final String GRADLE_TASK = ":archforge-server-admin:flywayMigrateAll";

    private FlywayMigration() {
    }

    public record ModulePlan(String module, String historyTable, List<String> migrations) {
    }

    /** Local files only; the database's applied/pending state is deliberately unknown. */
    public record Preview(String target, String gradleTask, boolean appliedStateKnown, List<ModulePlan> modules) {
    }

    /** Reads the same root and flat module locations as the aggregate task, without opening the database. */
    public static Preview preview(Path repoRoot) {
        Path root = repoRoot.toAbsolutePath().normalize();
        if (!Files.isDirectory(root.resolve("archforge-server-admin"))) {
            throw new IllegalArgumentException("Migration tooling requires the ArchForge source repository");
        }
        List<ModulePlan> modules = new ArrayList<>();
        modules.add(module(root, "__root", root.resolve(
                "archforge-common/archforge-common-jpa/src/main/resources/db/migration/__root")));
        try (Stream<Path> projects = Files.list(root)) {
            for (Path project : projects.filter(Files::isDirectory)
                    .filter(path -> fileName(path).startsWith("archforge-module-"))
                    .sorted(Comparator.comparing(FlywayMigration::fileName)).toList()) {
                Path migrations = project.resolve("src/main/resources/db/migration");
                if (!Files.isDirectory(migrations)) {
                    continue;
                }
                try (Stream<Path> directories = Files.list(migrations)) {
                    for (Path directory : directories.filter(Files::isDirectory).sorted().toList()) {
                        modules.add(module(root, fileName(directory), directory));
                    }
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read local migration files", e);
        }
        modules.subList(1, modules.size()).sort(Comparator.comparing(ModulePlan::module));
        return new Preview("all", GRADLE_TASK, false, List.copyOf(modules));
    }

    private static String fileName(Path path) {
        return Objects.requireNonNull(path.getFileName(), "Expected a child path with a file name").toString();
    }

    private static ModulePlan module(Path root, String name, Path directory) {
        List<String> files = new ArrayList<>();
        if (Files.isDirectory(directory)) {
            try (Stream<Path> migrations = Files.list(directory)) {
                files = migrations.filter(Files::isRegularFile)
                        .filter(path -> fileName(path).endsWith(".sql"))
                        .map(path -> root.relativize(path).toString().replace('\\', '/')).sorted().toList();
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read migrations for " + name, e);
            }
        }
        String history = "__root".equals(name) ? "flyway_schema_history" : "flyway_schema_history_" + name.replace('-', '_');
        return new ModulePlan(name, history, files);
    }

    /** Runs the migration; returns the Gradle exit code (non-zero means the schema is NOT up to date). */
    public static int run(ProcessRunner runner, Path repoRoot) {
        DbPasswordResolver.Result password = DbPasswordResolver.resolve(repoRoot, null);
        Map<String, String> env = Map.of(
                "DB_PASSWORD", password.value(),
                "DB_USERNAME", DbPasswordResolver.resolveDbUsername(repoRoot));
        int code = runner.run(List.of("./gradlew", GRADLE_TASK, "-x", "test"), repoRoot, env, true);
        if (code != 0) {
            System.err.println("Flyway migration failed (" + GRADLE_TASK + " exit " + code +
                    "): the database schema is not up to date.");
        }
        return code;
    }
}
