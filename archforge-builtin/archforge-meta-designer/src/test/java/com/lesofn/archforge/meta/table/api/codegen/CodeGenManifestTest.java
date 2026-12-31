package com.lesofn.archforge.meta.table.api.codegen;

import static org.assertj.core.api.Assertions.assertThat;

import com.lesofn.archforge.meta.table.api.codegen.extension.CodeGenExtensionRegistry;
import com.lesofn.archforge.meta.table.api.domain.MetaColumn;
import com.lesofn.archforge.meta.table.api.domain.MetaColumnType;
import com.lesofn.archforge.meta.table.api.domain.MetaTable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CodeGenManifestTest {

    @TempDir
    Path project;

    private final MetaTableCodeGenerator generator = new MetaTableCodeGenerator(new CodeGenExtensionRegistry());

    private GeneratedResult generate(boolean refresh) {
        return generate(refresh, "Order note", List.of(titleColumn()));
    }

    private GeneratedResult generate(boolean refresh, String tableName) {
        return generate(refresh, tableName, List.of(titleColumn()));
    }

    private GeneratedResult generate(boolean refresh, String tableName, List<MetaColumn> columns) {
        MetaTable table = new MetaTable();
        table.setTableCode("order_note");
        table.setTableName(tableName);
        CodeGenOptions options = new CodeGenOptions();
        options.setProjectRoot(project);
        options.setBackendOutputDir(project.resolve("archforge-module-order-note"));
        options.setOverwrite(refresh);
        return generator.generate(table, columns, options);
    }

    private static MetaColumn titleColumn() {
        MetaColumn title = new MetaColumn();
        title.setColumnCode("title");
        title.setColumnName("Title");
        title.setDataType(MetaColumnType.STRING);
        title.setRequired(true);
        title.setNullable(false);
        return title;
    }

    private Map<String, GeneratedResult.Action> byFileName(GeneratedResult result) {
        return result.getActions().stream().collect(Collectors.toMap(
                action -> String.valueOf(action.path().getFileName()), GeneratedResult.FileAction::action, (a, b) -> a));
    }

    @Test
    void aFormatterRunDoesNotChangeTheFingerprint() {
        assertThat(CodeGenManifest.fingerprint("class A {\n    int x;\n}\n"))
                .isEqualTo(CodeGenManifest.fingerprint("class A { int x; }"))
                .isNotEqualTo(CodeGenManifest.fingerprint("class A { int y; }"));
    }

    @Test
    void theFirstRunCreatesEveryFileAndRecordsIt() {
        GeneratedResult result = generate(false);

        assertThat(result.getActions()).allMatch(action -> action.action() == GeneratedResult.Action.CREATE);
        Path module = project.resolve("archforge-module-order-note");
        assertThat(CodeGenManifest.read(project, module).files()).containsKey("build.gradle.kts")
                .hasSize(result.getActions().size());
    }

    @Test
    void aRefreshKeepsWhatWasEditedAndNeverDeletes() throws IOException {
        generate(false);
        Path module = project.resolve("archforge-module-order-note");
        Path service = module.resolve("src/main/java/com/lesofn/archforge/ordernote/internal/service/OrderNoteService.java");
        Files.writeString(service, Files.readString(service).replace("public class", "/* business rule */ public class"));
        Path handWritten = module.resolve("src/main/java/com/lesofn/archforge/ordernote/internal/service/Pricing.java");
        Files.writeString(handWritten, "package com.lesofn.archforge.ordernote.internal.service;\n\nclass Pricing {\n}\n");
        Path controller = module.resolve("src/main/java/com/lesofn/archforge/ordernote/internal/web/OrderNoteController.java");
        Files.writeString(controller, Files.readString(controller).replace("    ", "\t")); // a formatter, nothing else

        Map<String, GeneratedResult.Action> actions = byFileName(generate(true));

        assertThat(actions.get("OrderNoteService.java")).isEqualTo(GeneratedResult.Action.SKIPPED_MODIFIED);
        assertThat(actions.get("OrderNoteController.java")).isEqualTo(GeneratedResult.Action.UNCHANGED);
        assertThat(Files.readString(service)).contains("/* business rule */");
        assertThat(handWritten).exists();
    }

    @Test
    void aRefreshRewritesUntouchedNonMigrationFilesButNeverExistingMigrations() throws IOException {
        generate(false);
        Path module = project.resolve("archforge-module-order-note");

        Map<String, GeneratedResult.Action> actions = byFileName(generate(true, "Order note v2"));

        assertThat(actions.get("V2__order_note_menus.sql")).isEqualTo(GeneratedResult.Action.SKIPPED_MODIFIED);
        assertThat(actions.get("OrderNoteController.java")).isEqualTo(GeneratedResult.Action.UPDATE);
        assertThat(Files.readString(
                module.resolve("src/main/resources/db/migration/order-note/V2__order_note_menus.sql")))
                .contains("Order note")
                .doesNotContain("Order note v2");
        assertThat(Files.readString(
                module.resolve("src/main/java/com/lesofn/archforge/ordernote/internal/web/OrderNoteController.java")))
                .contains("Order note v2");
    }

    @Test
    void aRefreshNeverRewritesAnExistingMigrationWhenTheDefinitionChanges() throws IOException {
        generate(false);
        Path module = project.resolve("archforge-module-order-note");
        Path migration = module.resolve("src/main/resources/db/migration/order-note/V1__order_note_table.sql");
        String original = Files.readString(migration);
        MetaColumn note = new MetaColumn();
        note.setColumnCode("note");
        note.setColumnName("Note");
        note.setDataType(MetaColumnType.STRING);
        note.setRequired(false);
        note.setNullable(true);

        Map<String, GeneratedResult.Action> actions = byFileName(
                generate(true, "Order note", List.of(titleColumn(), note)));

        assertThat(actions.get("V1__order_note_table.sql")).isEqualTo(GeneratedResult.Action.SKIPPED_MODIFIED);
        assertThat(Files.readString(migration)).isEqualTo(original);
        assertThat(Files.readString(
                module.resolve("src/main/java/com/lesofn/archforge/ordernote/api/domain/OrderNote.java")))
                .contains("note");
    }

    @Test
    void aRefreshDoesNotRecreateAGeneratedFileTheUserDeleted() throws IOException {
        generate(false);
        Path module = project.resolve("archforge-module-order-note");
        Path deleted = module.resolve(
                "src/test/java/com/lesofn/archforge/ordernote/GeneratedTestApplication.java");
        Files.delete(deleted);

        Map<String, GeneratedResult.Action> actions = byFileName(generate(true));

        assertThat(actions.get("GeneratedTestApplication.java")).isEqualTo(GeneratedResult.Action.SKIPPED_MODIFIED);
        assertThat(deleted).doesNotExist();
    }

    @Test
    void aDirectoryTheGeneratorDidNotCreateIsNeverOverwritten() throws IOException {
        Path module = Files.createDirectories(project.resolve("archforge-module-order-note"));
        Files.writeString(module.resolve("build.gradle.kts"), "// mine\n");

        Map<String, GeneratedResult.Action> actions = byFileName(generate(true));

        assertThat(actions.get("build.gradle.kts")).isEqualTo(GeneratedResult.Action.SKIPPED_MODIFIED);
        assertThat(Files.readString(module.resolve("build.gradle.kts"))).isEqualTo("// mine\n");
    }

    @Test
    void javaLiteralCommentAndOperatorEditsRemainSignificant() {
        assertThat(CodeGenManifest.fingerprint("class A { String value = \"a b\"; }"))
                .isNotEqualTo(CodeGenManifest.fingerprint("class A { String value = \"a  b\"; }"));
        assertThat(CodeGenManifest.fingerprint("class A { int x = a + ++b; }"))
                .isNotEqualTo(CodeGenManifest.fingerprint("class A { int x = a++ + b; }"));
        assertThat(CodeGenManifest.fingerprint("class A { /* keep this */ int x; }"))
                .isNotEqualTo(CodeGenManifest.fingerprint("class A { /* keep  this */ int x; }"));
        assertThat(CodeGenManifest.fingerprint("class A { String text = \"\"\"\nline value\n\"\"\"; }"))
                .isNotEqualTo(CodeGenManifest.fingerprint("class A { String text = \"\"\"\nline  value\n\"\"\"; }"));
        assertThat(CodeGenManifest.fingerprint(Path.of("AGENTS.md"), "# Guide\none paragraph\n"))
                .isNotEqualTo(CodeGenManifest.fingerprint(Path.of("AGENTS.md"), "# Guide\none  paragraph\n"));
    }

    @Test
    void refreshPreservesAWhitespaceEditInsideGeneratedJavaLiterals() throws IOException {
        generate(false);
        Path controller = project.resolve(
                "archforge-module-order-note/src/main/java/com/lesofn/archforge/ordernote/internal/web/OrderNoteController.java");
        String edited = Files.readString(controller).replace("Order note", "Order  note");
        Files.writeString(controller, edited);
        assertThat(byFileName(generate(true, "Changed title")).get("OrderNoteController.java"))
                .isEqualTo(GeneratedResult.Action.SKIPPED_MODIFIED);
        assertThat(Files.readString(controller)).isEqualTo(edited);
    }

    @Test
    void legacyFingerprintsCannotAuthorizeAnOverwriteAfterRepeatedRefresh() throws Exception {
        generate(false);
        Path module = project.resolve("archforge-module-order-note");
        Map<String, String> legacy = new TreeMap<>();
        for (String name : CodeGenManifest.read(project, module).files().keySet()) {
            byte[] bytes = Files.readString(module.resolve(name)).replaceAll("\\s+", "").getBytes(StandardCharsets.UTF_8);
            legacy.put(name, HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
        }
        new CodeGenManifest("legacy", legacy).write(project, module);
        Path controller = module.resolve("src/main/java/com/lesofn/archforge/ordernote/internal/web/OrderNoteController.java");
        String edited = Files.readString(controller).replace("Order note", "Order  note");
        Files.writeString(controller, edited);
        assertThat(byFileName(generate(true)).get("OrderNoteController.java"))
                .isEqualTo(GeneratedResult.Action.SKIPPED_MODIFIED);
        assertThat(byFileName(generate(true, "Changed title")).get("OrderNoteController.java"))
                .isEqualTo(GeneratedResult.Action.SKIPPED_MODIFIED);
        assertThat(Files.readString(controller)).isEqualTo(edited);
    }
}
