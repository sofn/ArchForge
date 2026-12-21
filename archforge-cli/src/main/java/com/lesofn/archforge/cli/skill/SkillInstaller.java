package com.lesofn.archforge.cli.skill;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Makes the canonical AI assets in {@code .agents/} visible to tools that only read their own directory. Devin and
 * Codex read {@code AGENTS.md} and {@code .agents/} natively, so nothing is installed for them.
 */
public final class SkillInstaller {

    static final String BEGIN = "<!-- ARCHFORGE-SKILLS:BEGIN -->";
    static final String END = "<!-- ARCHFORGE-SKILLS:END -->";
    static final String CURSOR_RULE = BEGIN + "\n" +
            "Read `AGENTS.md` first. Skills live in `.agents/skills/<name>/SKILL.md` (index: `.agents/skills/index.yaml`).\n" +
            END + "\n";
    /** The files mirrored into {@code .claude/}: remove() deletes these and nothing the user put there. */
    static final String CLAUDE_MANIFEST = ".claude/.archforge-skills";
    private static final List<String> MIRRORED = List.of("skills", "agents", "commands");

    private SkillInstaller() {
    }

    /** Returns the number of files written. */
    public static int install(Path repoRoot, String tool) {
        try {
            return switch (tool) {
                case "claude" -> mirrorIntoClaude(repoRoot);
                case "cursor" -> writeCursorRule(repoRoot);
                case "codex", "devin" -> 0;
                default -> throw new IllegalArgumentException("Unsupported tool: " + tool);
            };
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to install skills for " + tool, e);
        }
    }

    public static void remove(Path repoRoot, String tool) {
        try {
            switch (tool) {
                case "claude" -> {
                    removeClaudeMirror(repoRoot);
                    stripBlock(repoRoot.resolve("CLAUDE.md"));
                }
                case "cursor" -> stripBlock(repoRoot.resolve(".cursor").resolve("rules").resolve("archforge.mdc"));
                // devin/codex write nothing now; strip the block older versions appended to AGENTS.md
                case "codex", "devin" -> stripBlock(repoRoot.resolve("AGENTS.md"));
                default -> throw new IllegalArgumentException("Unsupported tool: " + tool);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to remove skills for " + tool, e);
        }
    }

    private static int mirrorIntoClaude(Path repoRoot) throws IOException {
        removeClaudeMirror(repoRoot);
        Path agents = repoRoot.resolve(".agents");
        Path claude = repoRoot.resolve(".claude");
        List<String> written = new ArrayList<>();
        for (String kind : MIRRORED) {
            Path source = agents.resolve(kind);
            if (!Files.isDirectory(source)) {
                continue;
            }
            Path index = source.resolve("index.yaml");
            List<Path> files;
            try (Stream<Path> walk = Files.walk(source)) {
                files = walk.filter(Files::isRegularFile)
                        .filter(file -> !(kind.equals("skills") && file.equals(index))).sorted().toList();
            }
            for (Path file : files) {
                Path relative = Path.of(kind).resolve(source.relativize(file));
                Path target = claude.resolve(relative);
                if (Files.exists(target)) {
                    // The previous mirror was removed above, so this file belongs to the user — never overwrite it.
                    System.err.println("Skipping existing file not installed by archforge: " + relative.toString().replace('\\',
                            '/'));
                    continue;
                }
                Files.createDirectories(Objects.requireNonNull(target.getParent()));
                Files.copy(file, target);
                written.add(relative.toString().replace('\\', '/'));
            }
        }
        if (!written.isEmpty()) {
            Files.writeString(repoRoot.resolve(CLAUDE_MANIFEST), String.join("\n", written) + "\n", StandardCharsets.UTF_8);
        }
        return written.size();
    }

    private static void removeClaudeMirror(Path repoRoot) throws IOException {
        Path manifest = repoRoot.resolve(CLAUDE_MANIFEST);
        if (!Files.exists(manifest)) {
            return;
        }
        Path claude = repoRoot.resolve(".claude").toAbsolutePath().normalize();
        for (String line : Files.readAllLines(manifest, StandardCharsets.UTF_8)) {
            if (line.isBlank()) {
                continue;
            }
            Path file = claude.resolve(line).normalize();
            if (!file.startsWith(claude)) {
                continue; // a tampered manifest must not delete anything outside .claude/
            }
            Files.deleteIfExists(file);
            for (Path dir = file.getParent(); dir != null && !dir.equals(claude); dir = dir.getParent()) {
                if (!Files.isDirectory(dir) || !isEmpty(dir)) {
                    break;
                }
                Files.delete(dir);
            }
        }
        Files.delete(manifest);
    }

    private static boolean isEmpty(Path dir) throws IOException {
        try (Stream<Path> entries = Files.list(dir)) {
            return entries.findAny().isEmpty();
        }
    }

    private static int writeCursorRule(Path repoRoot) throws IOException {
        Path target = repoRoot.resolve(".cursor").resolve("rules").resolve("archforge.mdc");
        Files.createDirectories(Objects.requireNonNull(target.getParent()));
        String existing = Files.exists(target) ? Files.readString(target, StandardCharsets.UTF_8) : "";
        String without = strip(existing).stripTrailing();
        Files.writeString(target, (without.isBlank() ? "" : without + "\n\n") + CURSOR_RULE, StandardCharsets.UTF_8);
        return 1;
    }

    private static void stripBlock(Path file) throws IOException {
        if (Files.exists(file)) {
            Files.writeString(file, strip(Files.readString(file, StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
        }
    }

    private static String strip(String content) {
        int start = content.indexOf(BEGIN);
        if (start < 0) {
            return content;
        }
        int end = content.indexOf(END, start + BEGIN.length());
        if (end >= 0) {
            return content.substring(0, start) + content.substring(end + END.length());
        }
        return content;
    }
}
