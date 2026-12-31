package com.lesofn.archforge.cli.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class MetaCommandTest {

    /**
     * The one-shot sync process boots the admin application against the same database as a running server: it must
     * not serve HTTP, and it must not become a second db-scheduler node that picks up (and on shutdown waits for)
     * due jobs.
     */
    @Test
    void theSyncProcessIsNeitherAWebServerNorASchedulerNode() {
        List<String> args = MetaCommand.syncArgs("check", Path.of("project-definition", "meta"), new MetaCommand.SyncOptions(),
                false);

        assertTrue(args.contains("--spring.main.web-application-type=none"), args.toString());
        assertTrue(args.contains("--arch-forge.scheduler.enabled=false"), args.toString());
        assertTrue(args.contains("--arch-forge.meta.sync.mode=check"), args.toString());
        assertTrue(args.contains("--spring.devtools.restart.enabled=false"), args.toString());
    }

    @Test
    void syncEnvironmentDisablesDevtoolsRestartAndKeepsExistingToolOptions() {
        assertEquals("-Dspring.devtools.restart.enabled=false",
                MetaCommand.syncEnvironment("u", "p", null).get("JAVA_TOOL_OPTIONS"));
        assertEquals("-Xmx1g -Dspring.devtools.restart.enabled=false",
                MetaCommand.syncEnvironment("u", "p", "-Xmx1g").get("JAVA_TOOL_OPTIONS"));
        assertEquals("p", MetaCommand.syncEnvironment("u", "p", null).get("DB_PASSWORD"));
    }

    @Test
    void forcedDevtoolsSettingOverridesConflictingInheritedOptionsInTheJvm() throws Exception {
        String options = MetaCommand.syncEnvironment("u", "p", "-Dspring.devtools.restart.enabled=true -Xmx64m")
                .get("JAVA_TOOL_OPTIONS");
        ProcessBuilder builder = new ProcessBuilder(Path.of(java.util.Objects.requireNonNull(System.getProperty("java.home")),
                "bin", "java").toString(), "-XshowSettings:properties", "-version").redirectErrorStream(true);
        builder.environment().put("JAVA_TOOL_OPTIONS", java.util.Objects.requireNonNull(options));
        Process process = builder.start();
        try {
            org.junit.jupiter.api.Assertions.assertTrue(process.waitFor(30, java.util.concurrent.TimeUnit.SECONDS));
            String output;
            try (java.io.InputStream in = process.getInputStream()) {
                output = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
            assertEquals(0, process.exitValue(), output);
            org.junit.jupiter.api.Assertions.assertTrue(output.contains("spring.devtools.restart.enabled = false"), output);
        } finally {
            if (process.isAlive()) {
                process.destroy();
            }
        }
    }

    @Test
    void ddlArgsPassDefinitionDirectoryAndOptionalTable() {
        MetaCommand.SyncOptions options = new MetaCommand.SyncOptions();
        assertEquals(List.of("--definition-dir", "/tmp/defs"),
                MetaCommand.ddlArgs(Path.of("/tmp/defs"), options));
        options.table = "customer";
        assertEquals(List.of("--definition-dir", "/tmp/defs", "--table", "customer"),
                MetaCommand.ddlArgs(Path.of("/tmp/defs"), options));
    }

    @Test
    void generateArgsCarryOnlyWhatWasAsked() {
        MetaCommand.Generate options = new MetaCommand.Generate();
        options.table = "order_note";
        options.dryRun = true;
        options.json = true;
        options.errorModuleCode = 12;

        assertEquals(List.of("--table", "order_note", "--error-module-code", "12", "--dry-run", "--json"),
                MetaCommand.generateArgs(options));
    }

    @Test
    void generateRejectsATableCodeThatIsNotAnIdentifier() {
        MetaCommand.Generate options = new MetaCommand.Generate();
        options.table = "x; rm -rf /";

        assertThrows(IllegalArgumentException.class, () -> MetaCommand.generateArgs(options));
    }

    @Test
    void generationDefaultsToPreviewAndNeedsExplicitApply() {
        MetaCommand.Generate options = new MetaCommand.Generate();
        options.table = "order_note";
        assertTrue(MetaCommand.generateArgs(options).contains("--dry-run"));
        options.apply = true;
        assertEquals(List.of("--table", "order_note"), MetaCommand.generateArgs(options));
        options.dryRun = true;
        assertThrows(IllegalArgumentException.class, () -> MetaCommand.generateArgs(options));
    }

}
