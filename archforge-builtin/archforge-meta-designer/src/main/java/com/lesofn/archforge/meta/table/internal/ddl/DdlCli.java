package com.lesofn.archforge.meta.table.internal.ddl;

import com.lesofn.archforge.meta.table.api.ddl.ColumnTypeResolver;
import com.lesofn.archforge.meta.table.api.definition.MetaTableDefinitionCodec;
import com.lesofn.archforge.meta.table.api.definition.TableDefinition;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.internal.util.SqlIdentifier;
import de.thetaphi.forbiddenapis.SuppressForbidden;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Offline entry point printing complete CREATE TABLE and index DDL from definition YAML files. No database, no
 * Spring context — output is meant to be reviewed and placed into a module's Flyway {@code db/migration} directory
 * (ADR-0007 keeps DDL execution exclusively with Flyway). Run via
 * {@code ./gradlew -q :archforge-builtin:archforge-meta-designer:metaDdl --args="…"} or {@code archforge meta ddl}.
 */
public final class DdlCli {

    private DdlCli() {
    }

    @SuppressForbidden // CLI entry point writes generated SQL to stdout and diagnostics to stderr
    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    public static int run(String[] args, PrintStream out, PrintStream err) {
        String tableCode = null;
        String definitionDirArg = null;
        Path projectRoot = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (("--table".equals(arg) || "--definition-dir".equals(arg) || "--project-root".equals(arg)) &&
                    i + 1 < args.length) {
                String value = args[++i];
                if ("--table".equals(arg)) {
                    tableCode = value;
                } else if ("--definition-dir".equals(arg)) {
                    definitionDirArg = value;
                } else {
                    projectRoot = Path.of(value).toAbsolutePath().normalize();
                }
            } else {
                err.println("Unknown or incomplete argument: " + arg);
                return usage(err);
            }
        }

        Path dir;
        if (definitionDirArg != null) {
            dir = projectRoot.resolve(definitionDirArg).normalize();
        } else if (Files.isDirectory(projectRoot.resolve("project-definition/meta"))) {
            dir = projectRoot.resolve("project-definition/meta").normalize();
        } else {
            dir = projectRoot.resolve("archforge/meta").normalize();
        }

        List<Path> files = new ArrayList<>();
        try {
            if (tableCode != null) {
                SqlIdentifier.validateTableCode(tableCode);
                Path file = dir.resolve(tableCode + ".yaml").normalize();
                if (!Files.isRegularFile(file)) {
                    err.println("No definition file: " + file);
                    return 2;
                }
                files.add(file);
            } else if (Files.isDirectory(dir)) {
                try (Stream<Path> stream = Files.list(dir)) {
                    stream.filter(Files::isRegularFile)
                            .filter(p -> p.toString().endsWith(".yaml"))
                            .sorted(Comparator.comparing(Path::toString))
                            .forEach(files::add);
                }
                if (files.isEmpty()) {
                    err.println("No definition *.yaml files found in " + dir);
                    return 2;
                }
            } else {
                err.println("Definition directory does not exist: " + dir);
                return 2;
            }
        } catch (IOException | RuntimeException e) {
            err.println("Invalid table or definition directory: " + e.getMessage());
            return 2;
        }

        MetaTableDdlGenerator generator = new MetaTableDdlGenerator(new ColumnTypeResolver());
        StringBuilder sql = new StringBuilder();
        try {
            for (Path file : files) {
                TableDefinition definition = MetaTableDefinitionCodec.fromYaml(
                        Files.readString(file, StandardCharsets.UTF_8));
                MetaTable table = MetaTableDefinitionCodec.toTableEntity(definition);
                List<MetaColumn> columns = MetaTableDefinitionCodec.toColumnEntities(definition);
                if (table.getTablePrefix() == null) {
                    table.setTablePrefix("meta_");
                }
                SqlIdentifier.validateTableCode(table.getTableCode());
                SqlIdentifier.validatePhysicalTableName(table.getTablePrefix(), table.getTableCode());
                if (table.isManagedTable()) {
                    sql.append("-- meta-table ").append(table.getTableCode()).append(": managed physical table ")
                            .append(table.physicalTableName()).append("; DDL is maintained by its owning module.\n\n");
                    continue;
                }
                MetaTableDdlGenerator.DdlResult result = generator.generateCreateTable(table, columns);
                sql.append("-- meta-table ").append(table.getTableCode()).append(": physical table ")
                        .append(table.physicalTableName()).append('\n')
                        .append(result.createTableSql()).append(";\n");
                for (String indexSql : result.indexSqls()) {
                    if (!indexSql.isEmpty()) {
                        sql.append(indexSql).append(";\n");
                    }
                }
                sql.append('\n');
            }
        } catch (IOException e) {
            err.println("Failed to read definition YAML: " + e.getMessage());
            return 2;
        } catch (RuntimeException e) {
            err.println("Failed to generate DDL from definition: " + e.getMessage());
            return 1;
        }
        out.print(sql);
        out.flush();
        return 0;
    }

    private static int usage(PrintStream err) {
        err.println("Usage: [--table <tableCode>] [--definition-dir <dir>] [--project-root <dir>]");
        return 2;
    }
}
