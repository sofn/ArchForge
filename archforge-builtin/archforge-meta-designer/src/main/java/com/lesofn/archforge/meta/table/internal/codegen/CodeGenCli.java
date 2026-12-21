package com.lesofn.archforge.meta.table.internal.codegen;

import com.lesofn.archforge.meta.table.api.codegen.CodeGenModelFactory;
import com.lesofn.archforge.meta.table.api.codegen.CodeGenOptions;
import com.lesofn.archforge.meta.table.api.codegen.GeneratedResult;
import com.lesofn.archforge.meta.table.api.codegen.MetaTableCodeGenerator;
import com.lesofn.archforge.meta.table.api.codegen.extension.CodeGenExtensionRegistry;
import com.lesofn.archforge.meta.table.api.definition.MetaTableDefinitionCodec;
import com.lesofn.archforge.meta.table.api.definition.TableDefinition;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableValidator;
import de.thetaphi.forbiddenapis.SuppressForbidden;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;

/**
 * Offline entry point of the code generator: a definition YAML in, a business module out. No database, no Spring
 * context (ADR-0017). Run through {@code ./gradlew :archforge-builtin:archforge-meta-designer:codegen --args="…"} or
 * {@code archforge meta generate}.
 */
public final class CodeGenCli {

    private static final Set<String> FLAGS = Set.of("--refresh", "--dry-run", "--json");
    private static final Set<String> VALUES = Set.of("--project-root", "--table", "--definition-dir", "--out",
            "--base-package", "--base-path", "--error-module-code", "--frontend-dir");

    private CodeGenCli() {
    }

    @SuppressForbidden // CLI entry point writes its report to stdout
    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    public static int run(String[] args, PrintStream out, PrintStream err) {
        Map<String, String> values = new LinkedHashMap<>();
        List<String> flags = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            if (FLAGS.contains(args[i])) {
                flags.add(args[i]);
            } else if (VALUES.contains(args[i]) && i + 1 < args.length) {
                values.put(args[i], args[++i]);
            } else {
                err.println("Unknown or incomplete argument: " + args[i]);
                return 2;
            }
        }
        String rootArg = values.getOrDefault("--project-root", System.getProperty("user.dir"));
        String tableCode = values.get("--table");
        if (tableCode == null) {
            err.println("Usage: --table <tableCode> [--project-root <dir>] [--definition-dir <dir>] [--out <dir>]" +
                    " [--base-package <pkg>] [--base-path </admin/…>] [--error-module-code <1..99>]" +
                    " [--frontend-dir <dir>] [--refresh] [--dry-run] [--json]");
            return 2;
        }
        Path root = Path.of(rootArg).toAbsolutePath().normalize();

        MetaTable table;
        List<MetaColumn> columns;
        CodeGenOptions options = new CodeGenOptions();
        try {
            Path definition = definitionDir(root, values.get("--definition-dir")).resolve(tableCode + ".yaml");
            if (!Files.isRegularFile(definition)) {
                err.println("No definition file: " + definition);
                return 2;
            }
            TableDefinition parsed = MetaTableDefinitionCodec.fromYaml(
                    Files.readString(definition, StandardCharsets.UTF_8));
            table = MetaTableDefinitionCodec.toTableEntity(parsed);
            columns = MetaTableDefinitionCodec.toColumnEntities(parsed);
            new MetaTableValidator().validate(table, columns);

            options.setProjectRoot(root);
            options.setBackendOutputDir(Path.of(values.getOrDefault("--out",
                    "archforge-module-" + CodeGenModelFactory.toModuleSlug(tableCode))));
            options.setBasePackage(values.get("--base-package"));
            options.setBasePath(values.get("--base-path"));
            String moduleCode = values.get("--error-module-code");
            options.setErrorModuleCode(moduleCode == null ? null : Integer.valueOf(moduleCode));
            String frontend = values.get("--frontend-dir");
            options.setFrontendOutputDir(frontend == null ? null : Path.of(frontend));
            options.setOverwrite(flags.contains("--refresh"));
            options.setDryRun(flags.contains("--dry-run"));
        } catch (IOException | RuntimeException e) {
            err.println("Invalid definition or arguments: " + e.getMessage());
            return 2;
        }

        GeneratedResult result;
        try {
            result = new MetaTableCodeGenerator(new CodeGenExtensionRegistry()).generate(table, columns, options);
        } catch (RuntimeException e) {
            err.println("Generation failed: " + e.getMessage());
            return 1;
        }

        String module = root.relativize(result.getBackendDir()).toString().replace('\\', '/');
        List<Map<String, String>> actions = new ArrayList<>();
        for (GeneratedResult.FileAction action : result.getActions()) {
            Map<String, String> entry = new LinkedHashMap<>();
            entry.put("path", root.relativize(action.path()).toString().replace('\\', '/'));
            entry.put("action", action.action().name());
            actions.add(entry);
        }
        List<String> followUps = followUps(root, module, basePackage(options, tableCode));
        addSkipHints(followUps, result, root);

        if (flags.contains("--json")) {
            Map<String, Object> report = new LinkedHashMap<>();
            report.put("tableCode", tableCode);
            report.put("module", module);
            report.put("dryRun", options.isDryRun());
            report.put("actions", actions);
            report.put("followUps", followUps);
            out.println(JsonMapper.builder().build().writeValueAsString(report));
        } else {
            out.println((options.isDryRun() ? "Plan for " : "Generated ") + module + " from " + tableCode + ".yaml");
            actions.forEach(entry -> out.println("  " + entry.get("action") + "  " + entry.get("path")));
            out.println("Next:");
            followUps.forEach(step -> out.println("  - " + step));
        }
        return 0;
    }

    private static void addSkipHints(List<String> followUps, GeneratedResult result, Path root) {
        for (GeneratedResult.FileAction action : result.getActions()) {
            if (action.action() != GeneratedResult.Action.SKIPPED_MODIFIED) {
                continue;
            }
            Path path = action.path();
            String relative = root.relativize(path).toString().replace('\\', '/');
            if (relative.contains("/db/migration/") && Files.exists(path)) {
                followUps.add("existing migration left untouched: " + relative +
                        " — write a new V<n> migration for the schema change");
            } else if (!Files.exists(path)) {
                followUps.add("deleted generated file left deleted: " + relative +
                        " (restore it, or remove its entry from .archforge/codegen.json)");
            } else {
                followUps.add("modified since generation, left untouched: " + relative);
            }
        }
    }

    private static Path definitionDir(Path root, @Nullable String configured) {
        if (configured != null) {
            return root.resolve(configured).normalize();
        }
        Path repo = root.resolve("project-definition/meta");
        return Files.isDirectory(repo) ? repo : root.resolve("archforge/meta");
    }

    private static String basePackage(CodeGenOptions options, String tableCode) {
        String configured = options.getBasePackage();
        return configured != null && !configured.isBlank()
                ? configured
                : "com.lesofn.archforge." + CodeGenModelFactory.toJavaPackage(tableCode);
    }

    /** What the generator deliberately leaves to the caller: wiring into the build, the contract, the gates. */
    private static List<String> followUps(Path root, String module, String basePackage) {
        List<String> steps = new ArrayList<>();
        if (!contains(root.resolve("settings.gradle.kts"), "\"" + module + "\"")) {
            steps.add("settings.gradle.kts: add include(\"" + module + "\")");
        }
        if (module.startsWith("archforge-module-")) {
            if (!contains(root.resolve("archforge-server-admin/build.gradle.kts"), "\":" + module + "\"")) {
                steps.add("archforge-server-admin/build.gradle.kts: add api(project(\":" + module + "\"))");
            }
            if (!contains(root.resolve(
                    "archforge-server-admin/src/main/java/com/lesofn/archforge/server/admin/Application.java"),
                    "\"" + basePackage + "\"")) {
                steps.add("Application.scanBasePackages: add \"" + basePackage + "\"");
            }
            steps.add("repos.yaml: list " + module + " under modules");
        }
        steps.add("docs/specs/error-codes.md: add a row for the module's ProjectModule enum");
        steps.add("./gradlew spotlessApply");
        steps.add("./gradlew generateOpenApi   (needs Docker; commit spec/openapi.yaml in the same change)");
        steps.add("./gradlew verify -PexcludeTags=slow   (ModuleWiringConsistencyTest names any wiring still missing)");
        return steps;
    }

    private static boolean contains(Path file, String needle) {
        try {
            return Files.isRegularFile(file) && Files.readString(file, StandardCharsets.UTF_8).contains(needle);
        } catch (IOException e) {
            return false;
        }
    }
}
