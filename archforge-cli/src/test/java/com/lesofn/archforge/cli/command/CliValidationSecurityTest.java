package com.lesofn.archforge.cli.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

class CliValidationSecurityTest {

    @TempDir
    Path tempDir;

    @Test
    void metaCommandRejectsFlagInjectionInTableAndQuotesSpacesInDir() {
        MetaCommand.SyncOptions bad = new MetaCommand.SyncOptions();
        bad.table = "orders --arch-forge.meta.sync.apply=true";

        assertThrows(IllegalArgumentException.class,
                () -> MetaCommand.syncArgs("import", tempDir, bad, false));

        Path spacedDir = tempDir.resolve("My Projects/meta");
        MetaCommand.SyncOptions ok = new MetaCommand.SyncOptions();
        ok.table = "orders_v1";
        List<String> args = MetaCommand.syncArgs("check", spacedDir, ok, false);
        String formatted = MetaCommand.formatBootRunArgs(args);

        assertTrue(formatted.contains("\"--arch-forge.meta.sync.dir=" + spacedDir + "\""));
        assertTrue(formatted.contains("--arch-forge.meta.sync.table=orders_v1"));
    }

    @Test
    void newCommandRejectsInjectedGroupOrPackageAndHandlesHyphenatedGroup() throws Exception {
        int badGroup = new CommandLine(new NewCommand())
                .execute("order-app", "-d", tempDir.toString(), "--group", "com.evil\"); System.exit(1);//");
        assertEquals(1, badGroup);
        assertFalse(Files.exists(tempDir.resolve("order-app")));

        int badPkg = new CommandLine(new NewCommand())
                .execute("order-app", "-d", tempDir.toString(), "--package", "com.example; class Pwn {} //");
        assertEquals(1, badPkg);

        int keywordPkg = new CommandLine(new NewCommand())
                .execute("order-app", "-d", tempDir.toString(), "--package", "com.class.app");
        assertEquals(1, keywordPkg);

        int hyphenGroup = new CommandLine(new NewCommand())
                .execute("order-app", "-d", tempDir.toString(), "--group", "com.my-company");
        assertEquals(0, hyphenGroup);
        assertTrue(Files.exists(
                tempDir.resolve("order-app/src/main/java/com/mycompany/orderapp/Application.java")));
    }

    @Test
    void moduleCommandRejectsInvalidPackage() throws Exception {
        Files.writeString(tempDir.resolve("settings.gradle.kts"), "rootProject.name = \"demo\"\n");
        int code = new CommandLine(new ModuleCommand.New())
                .execute("billing", "-d", tempDir.toString(), "--package", "com.evil; //");
        assertEquals(1, code);
        assertFalse(Files.exists(tempDir.resolve("archforge-module-billing")));
    }
}
