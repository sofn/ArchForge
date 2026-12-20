package com.lesofn.archforge.cli.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.cli.config.Profile;
import com.lesofn.archforge.cli.config.YamlConfigPatcher;
import com.lesofn.archforge.cli.docker.ComposeSupport;
import com.lesofn.archforge.cli.proc.RecordingProcessRunner;
import com.lesofn.archforge.cli.render.TemplateWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

class CliOpsMediumTest {

    @TempDir
    Path tempDir;

    @Test
    void logsStackPassesEnvFileFollowAndService() throws Exception {
        Files.writeString(tempDir.resolve(".env"), "DB_PASSWORD=secret\n");
        RecordingProcessRunner runner = RecordingProcessRunner.succeeding();
        ComposeSupport compose = new ComposeSupport(runner, tempDir);

        compose.logsStack(Profile.prod, true, "server-admin");

        List<String> cmd = runner.calls.getFirst().command();
        assertTrue(cmd.contains("--env-file"));
        assertTrue(cmd.contains("-f"));
        assertEquals("server-admin", cmd.getLast());
    }

    @Test
    void yamlConfigPatcherAlsoPatchesServerWebDevYaml() throws Exception {
        Path webDev = tempDir.resolve("archforge-server-web/src/main/resources/application-dev.yaml");
        Files.createDirectories(java.util.Objects.requireNonNull(webDev.getParent()));
        Files.writeString(webDev, "spring:\r\n  datasource:\r\n    password: ${DB_PASSWORD:archforge}\r\n");

        Map<String, Boolean> result = YamlConfigPatcher.patchDevAndTest(tempDir);

        assertEquals(true, result.get("web-application-dev.yaml"));
        assertTrue(Files.readString(webDev).contains("${DB_PASSWORD:}"));
    }

    @Test
    void templateWriterSkipsDanglingSymlinkWithoutCreatingExternalTarget() throws Exception {
        Path outside = tempDir.resolve("outside.txt");
        Path link = tempDir.resolve("target.txt");
        Files.createSymbolicLink(link, outside);

        TemplateWriter writer = new TemplateWriter(Map.of("NAME", "demo", "GROUP", "com.example", "PACKAGE", "com.example.demo",
                "ARCHFORGE_VERSION", "0.1.0"));
        boolean wrote = writer.write("/templates/new/README.md", link, false);

        assertFalse(wrote);
        assertFalse(Files.exists(outside));
    }

    @Test
    void moduleNewUsesProjectDependenciesInsideArchForgeRepo() throws Exception {
        Files.writeString(tempDir.resolve("settings.gradle.kts"), "rootProject.name = \"ArchForge\"\n");
        Files.createDirectories(tempDir.resolve("archforge-common/archforge-common-jpa"));

        int code = new CommandLine(new ModuleCommand.New())
                .execute("billing", "-d", tempDir.toString(), "--package", "com.lesofn.archforge.billing");

        assertEquals(0, code);
        String buildKts = Files.readString(tempDir.resolve("archforge-module-billing/build.gradle.kts"));
        assertTrue(buildKts.contains("api(project(\":archforge-common:archforge-common-jpa\"))"));
        assertTrue(buildKts.contains("api(project(\":archforge-common:archforge-common-error\"))"));
    }

    @Test
    void doctorParsesJavaMajorFromProcessOutput() {
        assertEquals(25, DoctorCommand.parseJavaMajor("openjdk version \"25.0.3\" 2026-04-21\n"));
        assertEquals(17, DoctorCommand.parseJavaMajor("java version \"17.0.12\" 2024-07-16 LTS\n"));
        assertEquals(8, DoctorCommand.parseJavaMajor("java version \"1.8.0_421\"\n"));
        assertEquals(0, DoctorCommand.parseJavaMajor("garbage"));
    }

    @Test
    void cliLowGuardsRejectInvalidProfileToolAndMissingSettings() {
        assertEquals(1, new CommandLine(new InitCommand(tempDir, RecordingProcessRunner.succeeding()))
                .execute("--profile", "invalid"));
        assertEquals(1, new CommandLine(new SkillsCommand.Remove()).execute("unknown-tool"));
        assertEquals(1, new CommandLine(new ModuleCommand.New())
                .execute("billing", "-d", tempDir.toString()));
    }
}
