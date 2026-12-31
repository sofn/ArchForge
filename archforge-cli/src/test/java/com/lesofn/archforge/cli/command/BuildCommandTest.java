package com.lesofn.archforge.cli.command;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildCommandTest {

    @Test
    void forwardsTargetPlatformToBothBuildEngines() {
        assertTrue(BuildCommand.backendBuildCommand("web", "linux/arm64").contains("--imagePlatform=linux/arm64"));
        List<String> docker = BuildCommand.dockerBuildCommand(Path.of("Dockerfile"), "test:0.1.0", "linux/arm64");
        assertEquals("linux/arm64", docker.get(docker.indexOf("--platform") + 1));
        assertFalse(BuildCommand.backendBuildCommand("admin", "").stream().anyMatch(argument -> argument.startsWith(
                "--imagePlatform")));
    }

    @Test
    void rejectsUnsupportedPlatformBeforeBuilding() {
        BuildCommand command = new BuildCommand();
        command.platform = "linux/riscv64";
        assertEquals(1, command.call());
    }

    @TempDir
    Path tempDir;

    private Path root;
    private Path adminRepo;
    private Path webRepo;
    private Path context;

    @BeforeEach
    void setUp() throws IOException {
        root = tempDir.resolve("ArchForge");
        adminRepo = tempDir.resolve("ArchForgeAdmin");
        webRepo = tempDir.resolve("ArchForgeWeb");
        context = tempDir.resolve("context");

        write(root.resolve("archforge-server-admin/build/libs/archforge-server-admin.jar"), "admin-jar");
        write(root.resolve("archforge-server-web/build/libs/archforge-server-web.jar"), "web-jar");
        write(adminRepo.resolve("dist/index.html"), "<html>admin</html>");
        write(webRepo.resolve("apps/web/dist/index.html"), "<html>web</html>");
        write(webRepo.resolve("apps/web/dist-server/server/index.js"), "export {};");
        write(webRepo.resolve("apps/web/package.json"), "{\"type\":\"module\"}");
    }

    @Test
    void stagesWebDistDistServerAndPackageAndClearsTheOldContext() throws IOException {
        write(context.resolve("web/old-standalone.js"), "stale");
        write(context.resolve("web-static/old.js"), "stale");

        BuildCommand.stage(context, root, adminRepo, webRepo);

        assertTrue(Files.exists(context.resolve("admin/index.html")));
        assertTrue(Files.exists(context.resolve("web/dist/index.html")));
        assertTrue(Files.exists(context.resolve("web/dist-server/server/index.js")));
        assertTrue(Files.readString(context.resolve("web/package.json")).contains("\"type\":\"module\""));
        assertTrue(Files.exists(context.resolve("server-admin.jar")));
        assertTrue(Files.exists(context.resolve("server-web.jar")));
        assertFalse(Files.exists(context.resolve("web/old-standalone.js")));
        assertFalse(Files.exists(context.resolve("web-static/old.js")));
    }

    @Test
    void missingDistServerIsNamedInTheError() throws IOException {
        deleteRecursively(webRepo.resolve("apps/web/dist-server"));

        UncheckedIOException error = assertThrows(
                UncheckedIOException.class, () -> BuildCommand.stage(context, root, adminRepo, webRepo));

        String message = String.valueOf(error.getMessage());
        assertTrue(message.contains("dist-server"), message);
    }

    private static void write(Path file, String content) throws IOException {
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(file, content);
    }

    private static void deleteRecursively(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted((a, b) -> b.compareTo(a)).forEach(path -> {
                try {
                    Files.delete(path);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
    }
}
