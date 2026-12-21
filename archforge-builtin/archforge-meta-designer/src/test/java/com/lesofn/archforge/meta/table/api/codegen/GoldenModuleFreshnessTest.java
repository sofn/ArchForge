package com.lesofn.archforge.meta.table.api.codegen;

import static org.assertj.core.api.Assertions.assertThat;

import com.lesofn.archforge.meta.table.api.codegen.extension.CodeGenExtensionRegistry;
import com.lesofn.archforge.meta.table.api.definition.MetaTableDefinitionCodec;
import com.lesofn.archforge.meta.table.api.definition.TableDefinition;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import com.lesofn.archforge.meta.table.internal.validator.MetaTableValidator;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code archforge-codegen-golden} is what the generator produces from {@code golden_item.yaml}, committed and built
 * under every gate like any module. This test regenerates it and compares: a template change shows up as a diff in
 * the golden module, and code the gates reject fails that module's build (ADR-0017).
 *
 * <p>
 * Whitespace is ignored — the committed copy went through Spotless. Refresh with {@code -Pgolden.update=true}, then
 * run {@code :archforge-codegen-golden:spotlessApply}.
 */
class GoldenModuleFreshnessTest {

    private static final String GOLDEN_DIR = "archforge-codegen-golden";

    @TempDir
    Path workspace;

    @Test
    void theCommittedGoldenModuleIsWhatTheGeneratorProduces() throws IOException {
        Path generated = generate(workspace);
        Path committed = repoRoot().resolve(GOLDEN_DIR);

        if (Boolean.getBoolean("golden.update")) {
            for (Map.Entry<String, String> file : sources(generated).entrySet()) {
                Path target = committed.resolve(file.getKey());
                Files.createDirectories(Objects.requireNonNull(target.getParent()));
                Files.writeString(target, Files.readString(generated.resolve(file.getKey())), StandardCharsets.UTF_8);
            }
            for (String stale : sources(committed).keySet()) {
                if (!Files.exists(generated.resolve(stale))) {
                    Files.delete(committed.resolve(stale));
                }
            }
            return;
        }

        assertThat(sources(committed))
                .as("regenerate with -Pgolden.update=true, then :archforge-codegen-golden:spotlessApply")
                .isEqualTo(sources(generated));
    }

    private static Path generate(Path workspace) throws IOException {
        String yaml;
        try (InputStream in = Objects.requireNonNull(
                GoldenModuleFreshnessTest.class.getResourceAsStream("/codegen/golden_item.yaml"))) {
            yaml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        TableDefinition definition = MetaTableDefinitionCodec.fromYaml(yaml);
        MetaTable table = MetaTableDefinitionCodec.toTableEntity(definition);
        new MetaTableValidator().validate(table, MetaTableDefinitionCodec.toColumnEntities(definition));

        CodeGenOptions options = new CodeGenOptions();
        options.setProjectRoot(workspace);
        options.setBackendOutputDir(workspace.resolve(GOLDEN_DIR));
        options.setBasePackage("com.lesofn.archforge.goldenitem");
        options.setErrorModuleCode(99);
        new MetaTableCodeGenerator(new CodeGenExtensionRegistry())
                .generate(table, MetaTableDefinitionCodec.toColumnEntities(definition), options);
        return workspace.resolve(GOLDEN_DIR);
    }

    /** Relative path → content with all whitespace removed, for every file outside build output. */
    private static Map<String, String> sources(Path module) throws IOException {
        Map<String, String> files = new TreeMap<>();
        if (!Files.isDirectory(module)) {
            return files;
        }
        try (Stream<Path> walk = Files.walk(module)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                String relative = module.relativize(file).toString().replace('\\', '/');
                if (relative.startsWith("build/") || relative.startsWith(".gradle/")) {
                    continue;
                }
                files.put(relative, Files.readString(file).replaceAll("\\s+", ""));
            }
        }
        return files;
    }

    private static Path repoRoot() {
        Path cursor = Path.of("").toAbsolutePath();
        while (!Files.exists(cursor.resolve("settings.gradle.kts"))) {
            cursor = Objects.requireNonNull(cursor.getParent(), "not inside the ArchForge repository");
        }
        return cursor;
    }
}
