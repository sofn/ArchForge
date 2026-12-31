package com.lesofn.archforge.cli.command;

import com.lesofn.archforge.cli.config.DbPasswordResolver;
import com.lesofn.archforge.cli.config.ProjectPaths;
import com.lesofn.archforge.cli.proc.ProcessRunner;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * Meta-table definition sync: {@code archforge meta export|import}. Wraps the
 * server-admin {@code MetaTableSyncCliRunner} via bootRun args — the DB access
 * stays inside the Spring context (datasource config, transactions) instead of
 * duplicating it in the cli.
 */
@Command(
        mixinStandardHelpOptions = true,
        name = "meta",
        description = "Meta-table definition sync (definition YAML <-> DB)",
        subcommands = {
                MetaCommand.Export.class,
                MetaCommand.Import.class,
                MetaCommand.Check.class,
                MetaCommand.Generate.class,
                MetaCommand.Ddl.class
        })
public class MetaCommand implements Callable<Integer> {

    @Spec
    CommandSpec spec;

    @Override
    public Integer call() {
        spec.commandLine().usage(spec.commandLine().getOut());
        return 0;
    }

    static class SyncOptions {
        @Option(names = {
                "-d", "--dir"
        }, description = "Definition directory (default: archforge/meta in generated projects," +
                " project-definition/meta in the ArchForge repo)")
        @Nullable
        String dir;

        @Option(names = "--table", description = "Single tableCode (default: all enabled tables)")
        @Nullable
        String table;
    }

    @Command(
            mixinStandardHelpOptions = true,
            name = "export",
            description = "Export meta-table definitions from DB to YAML files")
    static class Export implements Callable<Integer> {

        @picocli.CommandLine.Mixin
        SyncOptions options = new SyncOptions();

        @Override
        public Integer call() {
            return runSync("export", options, false);
        }
    }

    @Command(
            mixinStandardHelpOptions = true,
            name = "import",
            description = "Import definition YAML files into DB (dry-run unless --apply)")
    static class Import implements Callable<Integer> {

        @picocli.CommandLine.Mixin
        SyncOptions options = new SyncOptions();

        @Option(names = "--apply", description = "Write changes to the DB (default: dry-run diff report)")
        boolean apply;

        @Override
        public Integer call() {
            return runSync("import", options, apply);
        }
    }

    @Command(
            mixinStandardHelpOptions = true,
            name = "check",
            description = "Compare definition YAML files against the DB (exit 1 on drift or on registered tables without a physical table)")
    static class Check implements Callable<Integer> {

        @picocli.CommandLine.Mixin
        SyncOptions options = new SyncOptions();

        @Override
        public Integer call() {
            return runSync("check", options, false);
        }
    }

    @Command(
            mixinStandardHelpOptions = true,
            name = "generate",
            description = "Generate a business module from a definition YAML (offline: no database, no server)")
    static class Generate implements Callable<Integer> {

        @Option(names = "--table", required = true, description = "tableCode of the definition (<dir>/<tableCode>.yaml)")
        String table;

        @Option(names = {
                "-d", "--dir"
        }, description = "Definition directory (default: project-definition/meta, else archforge/meta)")
        @Nullable
        String dir;

        @Option(names = "--out", description = "Module directory (default: archforge-module-<table-code>)")
        @Nullable
        String out;

        @Option(names = "--base-package", description = "Base package (default: com.lesofn.archforge.<tablecode>)")
        @Nullable
        String basePackage;

        @Option(names = "--base-path", description = "HTTP base path (default: /admin/<table-code>)")
        @Nullable
        String basePath;

        @Option(names = "--error-module-code", description = "Error-code module number, 1..99 (default: 50..99 by hash)")
        @Nullable
        Integer errorModuleCode;

        @Option(names = "--frontend-dir", description = "Also generate admin pages into this directory")
        @Nullable
        String frontendDir;

        @Option(names = "--refresh", description = "Update an existing generated module (unchanged files only)")
        boolean refresh;

        @Option(names = "--apply", description = "Write the generated files (default: preview only)")
        boolean apply;

        @Option(names = "--dry-run", description = "Print the file plan, write nothing")
        boolean dryRun;

        @Option(names = "--json", description = "Print the report as one JSON object")
        boolean json;

        @Override
        public Integer call() {
            Path root = ProjectPaths.repoRoot();
            if (!Files.isDirectory(root.resolve("archforge-builtin/archforge-meta-designer"))) {
                System.err.println("meta generate needs the designer module — available in the ArchForge repository," +
                        " not in generated projects yet.");
                return 1;
            }
            List<String> args;
            try {
                args = generateArgs(this);
            } catch (IllegalArgumentException e) {
                System.err.println(e.getMessage());
                return 2;
            }
            return new ProcessRunner().run(
                    List.of("./gradlew", "-q", ":archforge-builtin:archforge-meta-designer:codegen",
                            "--args=" + formatBootRunArgs(args)),
                    root, Map.of(), true);
        }
    }

    @Command(
            mixinStandardHelpOptions = true,
            name = "ddl",
            description = "Print complete CREATE TABLE and index DDL from definition YAML (offline, for a Flyway migration)")
    static class Ddl implements Callable<Integer> {

        @picocli.CommandLine.Mixin
        SyncOptions options = new SyncOptions();

        @Override
        public Integer call() {
            Path root = ProjectPaths.repoRoot();
            if (!Files.isDirectory(root.resolve("archforge-builtin/archforge-meta-designer"))) {
                System.err.println("meta ddl needs the designer module — available in the ArchForge repository.");
                return 1;
            }
            String defaultDir = defaultDefinitionDir(root);
            Path dir = root.resolve(options.dir != null ? options.dir : defaultDir).normalize();
            List<String> args;
            try {
                args = ddlArgs(dir, options);
            } catch (IllegalArgumentException e) {
                System.err.println(e.getMessage());
                return 2;
            }
            return new ProcessRunner().run(
                    List.of("./gradlew", "-q", ":archforge-builtin:archforge-meta-designer:metaDdl",
                            "--args=" + formatBootRunArgs(args)),
                    root, Map.of(), true);
        }
    }

    /** Arguments of the offline DDL printer (package-private for tests). */
    static List<String> ddlArgs(Path dir, SyncOptions options) {
        List<String> args = new ArrayList<>(List.of("--definition-dir", dir.toAbsolutePath().normalize().toString()));
        if (options.table != null) {
            if (!TABLE_CODE_PATTERN.matcher(options.table).matches()) {
                throw new IllegalArgumentException("Invalid --table value '" + options.table +
                        "' — use letters, digits, underscores, or dashes.");
            }
            args.add("--table");
            args.add(options.table);
        }
        return args;
    }

    static String defaultDefinitionDir(Path root) {
        return Files.isDirectory(root.resolve("archforge")) ? "archforge/meta" : "project-definition/meta";
    }

    /** Arguments of the offline generator (package-private for tests). */
    static List<String> generateArgs(Generate options) {
        if (!TABLE_CODE_PATTERN.matcher(options.table).matches()) {
            throw new IllegalArgumentException("Invalid --table value '" + options.table +
                    "' — use letters, digits, underscores, or dashes.");
        }
        List<String> args = new ArrayList<>(List.of("--table", options.table));
        addValue(args, "--definition-dir", options.dir);
        addValue(args, "--out", options.out);
        addValue(args, "--base-package", options.basePackage);
        addValue(args, "--base-path", options.basePath);
        addValue(args, "--error-module-code", options.errorModuleCode == null ? null : options.errorModuleCode.toString());
        addValue(args, "--frontend-dir", options.frontendDir);
        if (options.refresh) {
            args.add("--refresh");
        }
        if (options.apply && options.dryRun) {
            throw new IllegalArgumentException("--apply and --dry-run cannot be combined");
        }
        if (!options.apply) {
            args.add("--dry-run");
        }
        if (options.json) {
            args.add("--json");
        }
        return args;
    }

    private static void addValue(List<String> args, String name, @Nullable String value) {
        if (value != null) {
            args.add(name);
            args.add(value);
        }
    }

    private static final java.util.regex.Pattern TABLE_CODE_PATTERN = java.util.regex.Pattern.compile("^[A-Za-z0-9_-]+$");

    /** Application arguments of the one-shot sync process (package-private for tests). */
    static List<String> syncArgs(String mode, Path dir, SyncOptions options, boolean apply) {
        // source=db: a one-shot sync process must neither shadow-verify nor
        // file-materialize before the requested mode runs (that would mask drift).
        List<String> args = new ArrayList<>(List.of(
                "--spring.main.web-application-type=none",
                "--spring.devtools.restart.enabled=false",
                "--arch-forge.meta.source=db",
                // not a db-scheduler node: it would pick up due jobs and wait for them on shutdown
                "--arch-forge.scheduler.enabled=false",
                "--arch-forge.meta.sync.mode=" + mode,
                "--arch-forge.meta.sync.dir=" + dir));
        if (options.table != null) {
            if (!TABLE_CODE_PATTERN.matcher(options.table).matches()) {
                throw new IllegalArgumentException("Invalid --table value '" + options.table +
                        "' — use letters, digits, underscores, or dashes.");
            }
            args.add("--arch-forge.meta.sync.table=" + options.table);
        }
        if (apply) {
            args.add("--arch-forge.meta.sync.apply=true");
        }
        return args;
    }

    /** Formats arguments for Gradle BootRun {@code --args=...}, safely quoting paths with spaces or quotes. */
    static String formatBootRunArgs(List<String> args) {
        List<String> quoted = new ArrayList<>(args.size());
        for (String arg : args) {
            if (arg.indexOf('\n') >= 0 || arg.indexOf('\r') >= 0) {
                throw new IllegalArgumentException("Argument must not contain newlines");
            }
            if (arg.chars().anyMatch(c -> Character.isWhitespace(c) || c == '"' || c == '\'' || c == '\\')) {
                quoted.add("\"" + arg.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
            } else {
                quoted.add(arg);
            }
        }
        return String.join(" ", quoted);
    }

    private static int runSync(String mode, SyncOptions options, boolean apply) {
        Path root = ProjectPaths.repoRoot();
        // bootRun's cwd is the module dir — resolve the definition dir against
        // the project root. Generated projects use archforge/meta (scaffolded
        // placeholder); this repo can't — its root `archforge` is a script
        // file, so the dogfood dir is project-definition/meta instead.
        String defaultDir = defaultDefinitionDir(root);
        Path dir = root.resolve(options.dir != null ? options.dir : defaultDir).normalize();

        // The sync runner lives in server-admin (designer module on classpath).
        // Generated projects without the designer artifact get a clear refusal.
        if (!Files.exists(root.resolve("archforge-server-admin"))) {
            System.err.println("meta sync requires the designer module on the app classpath" +
                    " — available in the ArchForge repo, not in generated projects yet.");
            return 1;
        }

        List<String> args = syncArgs(mode, dir, options, apply);

        // bootRun connects to the dev datasource — resolve DB credentials the same
        // way `db init` does (env → .env).
        DbPasswordResolver.Result password = DbPasswordResolver.resolve(root, null);
        String username = DbPasswordResolver.resolveDbUsername(root);
        return new ProcessRunner()
                .run(
                        List.of(
                                "./gradlew", ":archforge-server-admin:bootRun",
                                "--args=" + formatBootRunArgs(args)),
                        root,
                        syncEnvironment(username, password.value(), System.getenv("JAVA_TOOL_OPTIONS")),
                        true);
    }

    /**
     * Environment for one-shot sync boots. DevTools restarts the app on a separate thread whose failure otherwise
     * leaves bootRun exit code 0; disabling restart makes startup failures exit the JVM with code 1.
     */
    static Map<String, String> syncEnvironment(String username, String password, @Nullable String existingJavaToolOptions) {
        Map<String, String> env = new java.util.LinkedHashMap<>();
        env.put("DB_USERNAME", username);
        env.put("DB_PASSWORD", password);
        String flag = "-Dspring.devtools.restart.enabled=false";
        env.put("JAVA_TOOL_OPTIONS", existingJavaToolOptions == null || existingJavaToolOptions.isBlank()
                ? flag
                : flag + " " + existingJavaToolOptions);
        return env;
    }
}
