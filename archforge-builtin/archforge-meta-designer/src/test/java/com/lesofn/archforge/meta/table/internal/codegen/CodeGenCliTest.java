package com.lesofn.archforge.meta.table.internal.codegen;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CodeGenCliTest {

    @TempDir
    Path project;

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    @BeforeEach
    void definition() throws IOException {
        Path dir = Files.createDirectories(project.resolve("project-definition/meta"));
        Files.writeString(dir.resolve("order_note.yaml"), """
                tableCode: "order_note"
                tableName: "Order note"
                columns:
                - {columnCode: "title", columnName: "Title", dataType: "STRING", length: 64, nullable: false, required: true}
                """);
    }

    private int run(String... args) {
        return CodeGenCli.run(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    @Test
    void generatesABackendModuleFromTheDefinitionFileWithoutADatabase() {
        assertThat(run("--project-root", project.toString(), "--table", "order_note")).isZero();

        Path module = project.resolve("archforge-module-order-note");
        assertThat(module.resolve("src/main/java/com/lesofn/archforge/ordernote/api/domain/OrderNote.java")).exists();
        assertThat(module.resolve("src/main/java/com/lesofn/archforge/ordernote/internal/web/OrderNoteController.java"))
                .content().contains("@RequestMapping(\"/admin/order-note\")");
        assertThat(project.resolve("src/views")).doesNotExist();
    }

    @Test
    void aDryRunPrintsThePlanAndWritesNothing() throws IOException {
        assertThat(run("--project-root", project.toString(), "--table", "order_note", "--dry-run", "--json")).isZero();

        String json = out.toString(StandardCharsets.UTF_8).strip();
        assertThat(json).startsWith("{").contains("\"dryRun\":true")
                .contains("\"path\":\"archforge-module-order-note/build.gradle.kts\",\"action\":\"CREATE\"")
                .contains("\"followUps\":[");
        try (Stream<Path> entries = Files.list(project)) {
            assertThat(entries.map(path -> String.valueOf(path.getFileName()))).containsExactly("project-definition");
        }
    }

    @Test
    void theFollowUpsNameTheWiringTheGeneratorDoesNotDo() {
        run("--project-root", project.toString(), "--table", "order_note", "--dry-run");

        assertThat(out.toString(StandardCharsets.UTF_8))
                .contains("include(\"archforge-module-order-note\")")
                .contains("com.lesofn.archforge.ordernote")
                .contains("docs/specs/error-codes.md")
                .contains("./gradlew generateOpenApi");
    }

    @Test
    void anUnknownTableOrABrokenDefinitionIsAUsageError() throws IOException {
        assertThat(run("--project-root", project.toString(), "--table", "missing")).isEqualTo(2);
        assertThat(err.toString(StandardCharsets.UTF_8)).contains("missing.yaml");

        Files.writeString(project.resolve("project-definition/meta/order_note.yaml"), "tableCode: order_note\nnope: 1\n");
        assertThat(run("--project-root", project.toString(), "--table", "order_note")).isEqualTo(2);
    }

    @Test
    void frontendPagesAreGeneratedOnlyOnRequest() {
        assertThat(run("--project-root", project.toString(), "--table", "order_note",
                "--frontend-dir", "admin/src/views/order_note")).isZero();
        assertThat(project.resolve("admin/src/views/order_note/index.vue")).exists();
    }
}
