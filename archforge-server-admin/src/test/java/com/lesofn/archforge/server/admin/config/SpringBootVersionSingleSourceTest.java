package com.lesofn.archforge.server.admin.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The Spring Boot version was written fourteen times in eight build files; an upgrade was a search-and-replace that
 * could miss one. It is one entry in gradle.properties. The scaffold template cannot read that file — the project it
 * generates is not this build — so its literal is checked against it here.
 */
class SpringBootVersionSingleSourceTest {

    private static final Path REPO = Path.of("..");
    private static final Pattern LITERAL = Pattern.compile(
            "spring-boot-(dependencies|devtools):\\d|id\\(\"org\\.springframework\\.boot\"\\) version \"\\d");

    @Test
    void buildFilesTakeTheVersionFromGradleProperties() throws IOException {
        List<String> withLiteral;
        try (Stream<Path> files = Files.walk(REPO)) {
            withLiteral = files
                    .filter(p -> p.toString().endsWith(".gradle.kts"))
                    .filter(p -> !p.toString().contains("/build/") && !p.toString().contains("/templates/") && !p.toString()
                            .contains("/.worktrees/") && !p.toString().contains("/node_modules/"))
                    .filter(p -> {
                        try {
                            return LITERAL.matcher(Files.readString(p)).find();
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    })
                    .map(p -> REPO.relativize(p).toString())
                    .sorted()
                    .toList();
        }

        assertEquals(List.of(), withLiteral, "build files with a literal Spring Boot version");
    }

    @Test
    void theScaffoldTemplateNamesTheSameVersion() throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(REPO.resolve("gradle.properties"))) {
            properties.load(reader);
        }
        String version = properties.getProperty("springBootVersion", "<not set>");
        String template = Files.readString(REPO.resolve(
                "archforge-cli/src/main/resources/templates/new/build.gradle.kts"));

        assertTrue(template.contains("id(\"org.springframework.boot\") version \"" + version + "\""), version);
        assertEquals(2, template.split("spring-boot-dependencies:" + Pattern.quote(version) + "\"", -1).length - 1);
    }
}
