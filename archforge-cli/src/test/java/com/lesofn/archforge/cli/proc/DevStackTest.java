package com.lesofn.archforge.cli.proc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DevStackTest {

    @TempDir
    Path tempDir;

    @Test
    void shellEnvironmentTakesPrecedenceOverDotEnv() throws Exception {
        Files.writeString(tempDir.resolve(".env"),
                "DB_PASSWORD=\"old-from-dotenv\"\nCUSTOM_FROM_DOTENV='quoted-val'\nSHELL_WINS=from-dotenv\n");

        Map<String, String> resolved = DevStack.resolveServiceEnv(
                tempDir, Map.of("SHELL_WINS", "from-shell"), "archforge", "new-from-shell");

        assertEquals("new-from-shell", resolved.get("DB_PASSWORD"));
        assertEquals("quoted-val", resolved.get("CUSTOM_FROM_DOTENV"));
        assertFalse(resolved.containsKey("SHELL_WINS"), "shell env var must not be overwritten by .env");
    }

    @Test
    void liveProcessVerifiesStartTimestampToPreventPidReuseKills() throws Exception {
        ProcessHandle current = ProcessHandle.current();
        DevStack.writePid(tempDir, "self", current);
        assertTrue(DevStack.liveProcess(tempDir, "self").isPresent());

        // Same live PID with mismatched start timestamp must NOT match (PID reuse protection)
        Files.writeString(DevStack.runDir(tempDir).resolve("reused.pid"), current.pid() + ":12345");
        assertTrue(DevStack.liveProcess(tempDir, "reused").isEmpty());
    }
}
