package com.lesofn.archforge.server.admin.architecture;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.lesofn.archforge.ModulithRoot;
import com.lesofn.archforge.server.admin.Application;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.modulith.core.ApplicationModules;

/**
 * L4 modules are assembled into server-admin by default (docs/specs/module-governance.md). A missing wiring step
 * fails nothing else: the module compiles, its beans are simply never created and its endpoints never exist.
 */
@Tag("contract")
class ModuleWiringConsistencyTest {

    private static final Path REPO = Path.of("..");
    private static final Pattern MODULE_INCLUDE = Pattern.compile("^include\\(\"(archforge-module-[a-z0-9-]+)\"\\)",
            Pattern.MULTILINE);
    private static final Pattern MODULE_ID = Pattern.compile("@ApplicationModule\\(\\s*id\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern PACKAGE = Pattern.compile("^package\\s+([\\w.]+);", Pattern.MULTILINE);

    @Test
    void everyBusinessModuleIsAssembledIntoServerAdmin() throws IOException {
        ApplicationModules modules = ApplicationModules.of(ModulithRoot.class);
        SpringBootApplication application = Objects.requireNonNull(
                Application.class.getAnnotation(SpringBootApplication.class));
        Set<String> scanned = Set.of(application.scanBasePackages());
        String adminBuild = Files.readString(REPO.resolve("archforge-server-admin/build.gradle.kts"));

        List<String> problems = new ArrayList<>();
        Matcher include = MODULE_INCLUDE.matcher(Files.readString(REPO.resolve("settings.gradle.kts")));
        while (include.find()) {
            String directory = include.group(1);
            if (!adminBuild.contains("project(\":" + directory + "\")")) {
                problems.add(directory + ": add api(project(\":" + directory +
                        "\")) to archforge-server-admin/build.gradle.kts");
            }
            Optional<String> moduleInfo = moduleInfo(REPO.resolve(directory));
            if (moduleInfo.isEmpty()) {
                problems.add(directory + ": no package-info.java with @ApplicationModule(id = \"…\") in src/main/java");
                continue;
            }
            Matcher id = MODULE_ID.matcher(moduleInfo.get());
            Matcher rootPackage = PACKAGE.matcher(moduleInfo.get());
            if (!id.find() || !rootPackage.find()) {
                problems.add(directory + ": cannot read the module id or package from its root package-info.java");
                continue;
            }
            if (!scanned.contains(rootPackage.group(1))) {
                problems.add(directory + ": add \"" + rootPackage.group(1) + "\" to Application.scanBasePackages");
            }
            if (modules.getModuleByName(id.group(1)).isEmpty()) {
                problems.add(directory + ": module '" + id.group(1) + "' is not on server-admin's classpath");
            }
        }
        assertEquals(List.of(), problems);
    }

    /** Source of the module's root package-info.java (the one carrying @ApplicationModule), if any. */
    private static Optional<String> moduleInfo(Path moduleDirectory) throws IOException {
        Path sources = moduleDirectory.resolve("src/main/java");
        if (!Files.isDirectory(sources)) {
            return Optional.empty();
        }
        try (Stream<Path> files = Files.walk(sources)) {
            for (Path file : files.filter(path -> path.endsWith("package-info.java")).toList()) {
                String source = Files.readString(file);
                if (source.contains("@ApplicationModule")) {
                    return Optional.of(source);
                }
            }
        }
        return Optional.empty();
    }
}
