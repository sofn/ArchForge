package com.lesofn.archforge.server.admin.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * AI-facing assets drift silently: a skill without frontmatter is never offered to an agent, a relative link written
 * for a retired repository layout resolves nowhere, and a CODEOWNERS entry for a moved directory protects nothing.
 */
@Tag("contract")
class AgentAssetsConsistencyTest {

    private static final Path REPO = Path.of("..");
    private static final Pattern FRONTMATTER = Pattern.compile("\\A---\\R(.*?)\\R---\\R", Pattern.DOTALL);
    private static final Pattern FENCED_BLOCK = Pattern.compile("```.*?```", Pattern.DOTALL);
    private static final Pattern MARKDOWN_LINK = Pattern.compile("\\]\\(([^)#\\s]+)(?:#[^)]*)?\\)");
    private static final Pattern GRADLE_INCLUDE = Pattern.compile("^include\\(\"([^\"]+)\"\\)", Pattern.MULTILINE);
    /** Gate configuration and AI assets: weakening them needs an owner's review (AGENTS.md, anti-bypass rules). */
    private static final List<String> MUST_BE_OWNED = List.of(
            "/.agents/", "/AGENTS.md", "/CLAUDE.md", "/config/", "/.github/", "/build.gradle.kts", "/docs/adr/");
    /** Change archives dated on or after this day need a recorded, approving review to be marked done. */
    private static final LocalDate REVIEW_REQUIRED_SINCE = LocalDate.of(2026, 12, 21); // set to the day this lands
    private static final Pattern STATUS_DONE = Pattern.compile("Status:\\s*done", Pattern.CASE_INSENSITIVE);
    private static final Pattern VERDICT = Pattern.compile("^Verdict:\\s*(\\S+)", Pattern.MULTILINE);

    @Test
    void everySkillIsADirectoryWithANamedAndDescribedSkillFile() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Path entry : children(REPO.resolve(".agents/skills"))) {
            String name = fileName(entry);
            if (name.equals("index.yaml")) {
                continue;
            }
            Path skill = entry.resolve("SKILL.md");
            if (!Files.isRegularFile(skill)) {
                problems.add(name + ": expected a directory containing SKILL.md");
                continue;
            }
            Map<String, Object> meta = frontmatter(skill);
            if (!name.equals(meta.get("name"))) {
                problems.add(name + "/SKILL.md: frontmatter name must be '" + name + "' but is " + meta.get("name"));
            }
            if (!(meta.get("description") instanceof String description) || description.length() < 40) {
                problems.add(name + "/SKILL.md: frontmatter description is missing or too short to trigger on");
            }
        }
        assertEquals(List.of(), problems);
    }

    @Test
    void reviewerPersonasCarryNameAndDescription() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Path persona : children(REPO.resolve(".agents/agents"))) {
            String file = fileName(persona);
            Map<String, Object> meta = frontmatter(persona);
            if (!file.equals(meta.get("name") + ".md")) {
                problems.add(file + ": frontmatter name must match the file name");
            }
            if (!(meta.get("description") instanceof String description) || description.isBlank()) {
                problems.add(file + ": frontmatter description is missing");
            }
        }
        assertEquals(List.of(), problems);
    }

    @Test
    @SuppressWarnings("unchecked")
    void skillIndexPointsAtExistingFiles() throws IOException {
        Path skills = REPO.resolve(".agents/skills");
        Map<String, Object> index = new Yaml().load(Files.readString(skills.resolve("index.yaml")));
        List<String> missing = new ArrayList<>();
        for (Map<String, Object> skill : (List<Map<String, Object>>) Objects.requireNonNull(index.get("skills"))) {
            String file = String.valueOf(skill.get("file"));
            if (!Files.isRegularFile(skills.resolve(file).normalize())) {
                missing.add(skill.get("id") + " -> " + file);
            }
        }
        assertEquals(List.of(), missing);
    }

    @Test
    void relativeMarkdownLinksResolve() throws IOException {
        List<Path> documents = new ArrayList<>();
        for (String top : List.of("AGENTS.md", "CLAUDE.md", "CONTRIBUTING.md", "README.md", "README.zh-CN.md",
                "archforge-cli/README.md")) {
            documents.add(REPO.resolve(top));
        }
        for (String tree : List.of(".agents", "docs")) {
            try (Stream<Path> files = Files.walk(REPO.resolve(tree))) {
                files.filter(file -> file.toString().endsWith(".md"))
                        // change archives are historical records: they may cite files that have since moved
                        .filter(file -> !file.startsWith(REPO.resolve(".agents/changes")))
                        .forEach(documents::add);
            }
        }
        List<String> broken = new ArrayList<>();
        for (Path document : documents) {
            String text = FENCED_BLOCK.matcher(Files.readString(document)).replaceAll("");
            Path directory = Objects.requireNonNull(document.getParent());
            Matcher link = MARKDOWN_LINK.matcher(text);
            while (link.find()) {
                String target = link.group(1);
                if (target.startsWith("http://") || target.startsWith("https://") || target.startsWith("mailto:")) {
                    continue;
                }
                if (!Files.exists(directory.resolve(target).normalize())) {
                    broken.add(REPO.relativize(document) + " -> " + target);
                }
            }
        }
        assertEquals(List.of(), broken);
    }

    @Test
    void codeownersPathsExistAndCoverGateConfiguration() throws IOException {
        List<String> problems = new ArrayList<>();
        Set<String> owned = new TreeSet<>();
        for (String line : Files.readAllLines(REPO.resolve(".github/CODEOWNERS"))) {
            String trimmed = line.strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            String[] parts = trimmed.split("\\s+", -1);
            String pattern = parts[0];
            if (!pattern.contains("*") && !Files.exists(REPO.resolve(pattern.substring(1)))) {
                problems.add("CODEOWNERS path does not exist: " + pattern);
            }
            if (parts.length > 1) {
                owned.add(pattern);
            }
        }
        for (String required : MUST_BE_OWNED) {
            if (!owned.contains(required)) {
                problems.add("CODEOWNERS must give " + required + " an owner");
            }
        }
        assertEquals(List.of(), problems);
    }

    @Test
    @SuppressWarnings("unchecked")
    void reposYamlListsExactlyTheGradleModules() throws IOException {
        Set<String> included = new TreeSet<>();
        Matcher include = GRADLE_INCLUDE.matcher(Files.readString(REPO.resolve("settings.gradle.kts")));
        while (include.find()) {
            included.add(include.group(1).replace(':', '/'));
        }
        Map<String, Object> map = new Yaml().load(Files.readString(REPO.resolve("repos.yaml")));
        Set<String> listed = new TreeSet<>();
        for (Map<String, Object> repo : (List<Map<String, Object>>) Objects.requireNonNull(map.get("repos"))) {
            if ("ArchForge".equals(repo.get("name"))) {
                listed.addAll((List<String>) Objects.requireNonNull(repo.get("modules")));
            }
        }
        assertEquals(included, listed);
    }

    /**
     * "Reviewed" used to be a step in a diagram: fourteen archives, no review on record. A change is done only when
     * an independent reviewer's last verdict is {@code approve}.
     */
    @Test
    void doneChangesCarryAnApprovedReview() throws IOException {
        Path changes = REPO.resolve(".agents/changes");
        if (!Files.isDirectory(changes)) {
            return;
        }
        List<String> problems = new ArrayList<>();
        for (Path change : children(changes)) {
            String name = fileName(change);
            if (!Files.isDirectory(change) || name.length() < 10 || changeDate(name).isBefore(REVIEW_REQUIRED_SINCE)) {
                continue;
            }
            Path spec = change.resolve("spec.md");
            if (!Files.isRegularFile(spec) || !STATUS_DONE.matcher(Files.readString(spec)).find()) {
                continue;
            }
            Path review = change.resolve("review.md");
            if (!Files.isRegularFile(review)) {
                problems.add(name + ": marked done without review.md");
                continue;
            }
            String verdict = "";
            Matcher matcher = VERDICT.matcher(Files.readString(review));
            while (matcher.find()) {
                verdict = matcher.group(1);
            }
            if (!verdict.equals("approve")) {
                problems.add(name + ": the last verdict in review.md is '" + verdict + "', not 'approve'");
            }
        }
        assertEquals(List.of(), problems);
    }

    /** Directory names start with the change date; anything else (such as _templates) sorts as "long ago". */
    private static LocalDate changeDate(String directoryName) {
        try {
            return LocalDate.parse(directoryName.substring(0, 10));
        } catch (DateTimeParseException e) {
            return LocalDate.MIN;
        }
    }

    private static List<Path> children(Path directory) throws IOException {
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.sorted().toList();
        }
    }

    private static String fileName(Path path) {
        return Objects.requireNonNull(path.getFileName()).toString();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> frontmatter(Path file) throws IOException {
        Matcher matcher = FRONTMATTER.matcher(Files.readString(file));
        if (!matcher.find()) {
            return Map.of();
        }
        return new Yaml().load(matcher.group(1)) instanceof Map<?, ?> parsed ? (Map<String, Object>) parsed : Map.of();
    }
}
