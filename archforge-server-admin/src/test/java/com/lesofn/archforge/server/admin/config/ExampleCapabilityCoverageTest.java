package com.lesofn.archforge.server.admin.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A capability nobody uses is a claim nobody has checked: {@code @Idempotent} shipped with a key that never matched
 * twice, because no caller existed to notice. Every annotation the platform offers must therefore be used by the
 * example code (task, cms), or be listed below with the reason it is not.
 */
@Tag("contract")
class ExampleCapabilityCoverageTest {

    private static final Path REPO = Path.of("..");

    private static final List<String> PLATFORM = List.of("archforge-common", "archforge-infrastructure/src/main",
            "archforge-starters");

    /** The two example modules, and what the servers add for cms (its controllers stay in the servers, ADR-0016). */
    private static final List<String> EXAMPLES = List.of(
            "archforge-module-task/src/main",
            "archforge-module-cms/src/main",
            "archforge-server-admin/src/main/java/com/lesofn/archforge/server/admin/controller/cms",
            "archforge-server-web/src/main/java/com/lesofn/archforge/server/web/controller/WebCmsController.java");

    private static final Map<String, String> NOT_IN_THE_EXAMPLES = Map.of(
            "com.lesofn.archforge.common.sensitive.Sensitive", "shown by the user module: SysUser.email, phoneNumber",
            "com.lesofn.archforge.common.validation.ValidPassword", "shown by the user module: password rules",
            "com.lesofn.archforge.common.enums.dictionary.Dictionary", "shown by the platform enums (MenuTypeEnum)",
            "com.lesofn.archforge.infrastructure.security.sign.ApiSign", "no caller anywhere; the owner decides: give it " +
                    "a real entry point or remove it",
            "com.lesofn.archforge.starter.lock.annotation.DistributedLock", "no example needs a lock: db-scheduler " +
                    "already runs a job on one node only");

    private static final Pattern PACKAGE = Pattern.compile("^package ([\\w.]+);", Pattern.MULTILINE);
    private static final Pattern ANNOTATION = Pattern.compile("public @interface (\\w+)");

    @Test
    void everyPlatformAnnotationIsUsedByAnExampleOrSaysWhyNot() throws IOException {
        Map<String, Boolean> usedByAnExample = new TreeMap<>();
        String examples = sources(EXAMPLES).collect(Collectors.joining("\n"));
        sources(PLATFORM).forEach(source -> {
            Matcher annotation = ANNOTATION.matcher(source);
            Matcher pkg = PACKAGE.matcher(source);
            if (annotation.find() && pkg.find()) {
                String name = pkg.group(1) + "." + annotation.group(1);
                usedByAnExample.put(name, examples.contains("import " + name + ";"));
            }
        });

        List<String> neitherUsedNorExplained = usedByAnExample.entrySet().stream()
                .filter(entry -> !entry.getValue() && !NOT_IN_THE_EXAMPLES.containsKey(entry.getKey()))
                .map(Map.Entry::getKey)
                .toList();
        assertEquals(List.of(), neitherUsedNorExplained, "use it in archforge-module-task or the cms example, or add it " +
                "to NOT_IN_THE_EXAMPLES with the reason");

        List<String> staleExplanations = NOT_IN_THE_EXAMPLES.keySet().stream()
                .filter(name -> !Boolean.FALSE.equals(usedByAnExample.get(name)))
                .sorted()
                .toList();
        assertEquals(List.of(), staleExplanations, "these are used by an example now, or no longer exist: remove them " +
                "from NOT_IN_THE_EXAMPLES");
    }

    private static Stream<String> sources(List<String> roots) throws IOException {
        Stream<String> all = Stream.empty();
        for (String root : roots) {
            try (Stream<Path> files = Files.walk(REPO.resolve(root))) {
                List<String> contents = files
                        .filter(path -> path.toString().endsWith(".java"))
                        .filter(path -> !path.toString().contains("/build/") && !path.toString().contains("/src/test"))
                        .map(ExampleCapabilityCoverageTest::read)
                        .toList();
                all = Stream.concat(all, contents.stream());
            }
        }
        return all;
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
