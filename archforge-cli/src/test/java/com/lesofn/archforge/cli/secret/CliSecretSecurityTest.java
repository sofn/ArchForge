package com.lesofn.archforge.cli.secret;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.cli.config.DbPasswordResolver;
import com.lesofn.archforge.cli.docker.ComposeSupport;
import com.lesofn.archforge.cli.proc.ProcessRunner;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CliSecretSecurityTest {

    @TempDir
    Path tempDir;

    @Test
    void syncDbPasswordPipesSqlOverStdinAndNeverPutsPasswordInArgv() {
        List<String> capturedCmd = new ArrayList<>();
        StringBuilder capturedStdin = new StringBuilder();
        ProcessRunner recordingRunner = new ProcessRunner() {
            @Override
            public int runWithStdin(
                    List<String> command, Path workingDir, Map<String, String> extraEnv, String stdinContent) {
                capturedCmd.addAll(command);
                capturedStdin.append(stdinContent);
                return 0;
            }
        };

        ComposeSupport compose = new ComposeSupport(recordingRunner, tempDir);
        int code = compose.syncDbPassword("archforge", "SuperSecret123!");

        assertEquals(0, code);
        assertFalse(capturedCmd.stream().anyMatch(arg -> arg.contains("SuperSecret123!")),
                "plaintext password must never appear in process argv: " + capturedCmd);
        assertTrue(capturedStdin.toString().contains("ALTER USER \"archforge\" WITH PASSWORD 'SuperSecret123!';"));
    }

    @Test
    void secretEnvFileIsCreatedWithOwnerOnlyPermissionsAndRejectsNewlinePassword() throws Exception {
        Path envFile = tempDir.resolve(".env");
        SecretGenerator.writeIdempotent(envFile);

        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(envFile)));

        Path otherDir = Files.createDirectories(tempDir.resolve("other"));
        DbPasswordResolver.resolve(otherDir, "ValidPass123");
        assertEquals("rw-------",
                PosixFilePermissions.toString(Files.getPosixFilePermissions(otherDir.resolve(".env"))));

        assertThrows(IllegalArgumentException.class,
                () -> DbPasswordResolver.resolve(otherDir, "bad\nINJECTED=1"));
    }
}
