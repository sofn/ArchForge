package com.lesofn.archforge.cli.skill;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SkillInstallerTest {

    @TempDir
    Path repo;

    private void write(String relativePath, String content) throws IOException {
        Path file = repo.resolve(relativePath);
        Files.createDirectories(Objects.requireNonNull(file.getParent()));
        Files.writeString(file, content);
    }

    private void canonicalAssets() throws IOException {
        write(".agents/skills/index.yaml", "skills: []\n");
        write(".agents/skills/backend-api-design/SKILL.md", "---\nname: backend-api-design\n---\n");
        write(".agents/skills/archforge-project-standard/standard.md", "# standard\n");
        write(".agents/agents/spec-reviewer.md", "---\nname: spec-reviewer\n---\n");
        write(".agents/commands/propose.md", "# propose\n");
    }

    @Test
    void claudeInstallMirrorsSkillsAgentsAndCommands() throws IOException {
        canonicalAssets();

        assertEquals(4, SkillInstaller.install(repo, "claude"));

        assertTrue(Files.exists(repo.resolve(".claude/skills/backend-api-design/SKILL.md")));
        assertTrue(Files.exists(repo.resolve(".claude/skills/archforge-project-standard/standard.md")));
        assertTrue(Files.exists(repo.resolve(".claude/agents/spec-reviewer.md")));
        assertTrue(Files.exists(repo.resolve(".claude/commands/propose.md")));
        assertFalse(Files.exists(repo.resolve(".claude/skills/index.yaml")), "the index is not a skill");
        assertEquals(4, Files.readAllLines(repo.resolve(SkillInstaller.CLAUDE_MANIFEST)).size());
    }

    @Test
    void reinstallDropsWhatNoLongerExistsAndRemoveLeavesTheUsersFilesAlone() throws IOException {
        canonicalAssets();
        write(".claude/settings.json", "{}\n");
        write(".claude/skills/mine/SKILL.md", "# mine\n");
        SkillInstaller.install(repo, "claude");

        Files.delete(repo.resolve(".agents/commands/propose.md"));
        assertEquals(3, SkillInstaller.install(repo, "claude"));
        assertFalse(Files.exists(repo.resolve(".claude/commands/propose.md")));
        assertFalse(Files.exists(repo.resolve(".claude/commands")), "a directory emptied by the refresh goes too");

        SkillInstaller.remove(repo, "claude");
        assertFalse(Files.exists(repo.resolve(".claude/skills/backend-api-design")));
        assertFalse(Files.exists(repo.resolve(SkillInstaller.CLAUDE_MANIFEST)));
        assertTrue(Files.exists(repo.resolve(".claude/settings.json")));
        assertTrue(Files.exists(repo.resolve(".claude/skills/mine/SKILL.md")));
    }

    @Test
    void installSkipsAUserFileWithTheSameNameAndRemoveLeavesItAlone() throws IOException {
        canonicalAssets();
        write(".claude/commands/propose.md", "# my own command\n");

        assertEquals(3, SkillInstaller.install(repo, "claude"));
        assertEquals("# my own command\n", Files.readString(repo.resolve(".claude/commands/propose.md")));
        assertFalse(Files.readAllLines(repo.resolve(SkillInstaller.CLAUDE_MANIFEST)).contains("commands/propose.md"));

        SkillInstaller.remove(repo, "claude");
        assertEquals("# my own command\n", Files.readString(repo.resolve(".claude/commands/propose.md")));
    }

    @Test
    void toolsThatReadAgentsNativelyGetNothingWritten() throws IOException {
        canonicalAssets();
        write("AGENTS.md", "# rules\n");

        assertEquals(0, SkillInstaller.install(repo, "devin"));
        assertEquals(0, SkillInstaller.install(repo, "codex"));

        assertEquals("# rules\n", Files.readString(repo.resolve("AGENTS.md")));
        assertFalse(Files.exists(repo.resolve(".claude")));
    }

    @Test
    void removeStripsTheBlockOlderVersionsAppended() throws IOException {
        write("AGENTS.md", "# rules\n\n" + SkillInstaller.BEGIN + "\nold\n" + SkillInstaller.END + "\n");

        SkillInstaller.remove(repo, "devin");

        assertFalse(Files.readString(repo.resolve("AGENTS.md")).contains(SkillInstaller.BEGIN));
        assertTrue(Files.readString(repo.resolve("AGENTS.md")).contains("# rules"));
    }

    @Test
    void cursorGetsOneRuleFilePointingAtTheCanonicalAssets() throws IOException {
        assertEquals(1, SkillInstaller.install(repo, "cursor"));
        assertEquals(1, SkillInstaller.install(repo, "cursor"));

        String rule = Files.readString(repo.resolve(".cursor/rules/archforge.mdc"));
        assertTrue(rule.contains("AGENTS.md"));
        assertEquals(rule.indexOf(SkillInstaller.BEGIN), rule.lastIndexOf(SkillInstaller.BEGIN));
    }
}
