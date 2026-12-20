package com.lesofn.archforge.cli.secret;

import com.lesofn.archforge.common.encrypt.RsaEncrypter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Generates and persists ArchForge secrets without printing values.
 */
public final class SecretGenerator {

    static final String[] KEYS = {
            "DB_PASSWORD",
            "RSA_PUBLIC_KEY",
            "RSA_PRIVATE_KEY",
            "ARCH_FORGE_RSA_PRIVATE_KEY"
    };

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern ENV_LINE = Pattern.compile("^(?:export\\s+)?([A-Z0-9_]+)\\s*=(.*)$");

    private SecretGenerator() {
    }

    public static Map<String, String> generate() {
        Map<String, String> secrets = new LinkedHashMap<>();
        secrets.put("DB_PASSWORD", randomPassword(20));
        try {
            Map<String, String> rsa = RsaEncrypter.generateKeyPair();
            secrets.put("RSA_PUBLIC_KEY", rsa.get("publicKey"));
            secrets.put("RSA_PRIVATE_KEY", rsa.get("privateKey"));
            secrets.put("ARCH_FORGE_RSA_PRIVATE_KEY", rsa.get("privateKey"));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to generate RSA key pair", e);
        }
        return secrets;
    }

    /**
     * Writes missing keys into {@code envFile}. Existing keys are left untouched.
     *
     * @return newly written key/value pairs
     */
    public static Map<String, String> writeIdempotent(Path envFile) {
        try {
            Map<String, String> existing = readEnv(envFile);
            Map<String, String> targetValues = resolveConsistentSecrets(existing);
            Map<String, String> written = new LinkedHashMap<>();
            List<String> lines = Files.exists(envFile)
                    ? new ArrayList<>(Files.readAllLines(envFile, StandardCharsets.UTF_8))
                    : new ArrayList<>();
            for (String key : KEYS) {
                if (existing.containsKey(key) && !existing.get(key).isBlank()) {
                    continue;
                }
                String value = targetValues.get(key);
                if (value == null) {
                    continue;
                }
                upsertEnvLine(lines, key, value);
                written.put(key, value);
            }
            createOwnerOnlyFileIfAbsent(envFile);
            Files.write(envFile, lines, StandardCharsets.UTF_8);
            restrictOwnerOnly(envFile, false);
            return written;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to write env file: " + envFile, e);
        }
    }

    private static Map<String, String> resolveConsistentSecrets(Map<String, String> existing) {
        Map<String, String> generated = generate();
        String existingPrivate = firstNonBlank(
                existing.get("ARCH_FORGE_RSA_PRIVATE_KEY"),
                existing.get("RSA_PRIVATE_KEY"));
        if (existingPrivate != null) {
            try {
                String derivedPublic = RsaEncrypter.publicKeyOf(existingPrivate);
                generated.put("RSA_PRIVATE_KEY", existingPrivate);
                generated.put("ARCH_FORGE_RSA_PRIVATE_KEY", existingPrivate);
                generated.put("RSA_PUBLIC_KEY", derivedPublic);
            } catch (Exception ignored) {
                // Existing private key is unusable; keep freshly generated consistent pair for missing entries.
            }
        }
        return generated;
    }

    private static @org.jspecify.annotations.Nullable String firstNonBlank(
            @org.jspecify.annotations.Nullable String a, @org.jspecify.annotations.Nullable String b) {
        if (a != null && !a.isBlank()) {
            return a;
        }
        return (b != null && !b.isBlank()) ? b : null;
    }

    private static void upsertEnvLine(List<String> lines, String key, String value) {
        for (int i = 0; i < lines.size(); i++) {
            Matcher matcher = ENV_LINE.matcher(lines.get(i).trim());
            if (matcher.matches() && key.equals(matcher.group(1))) {
                lines.set(i, key + "=" + value);
                return;
            }
        }
        lines.add(key + "=" + value);
    }

    /** Creates {@code file} with POSIX {@code 0600} permissions when absent (safe fallback on non-POSIX FS). */
    public static void createOwnerOnlyFileIfAbsent(Path file) throws IOException {
        if (Files.exists(file)) {
            return;
        }
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try {
            Set<PosixFilePermission> perms = PosixFilePermissions.fromString("rw-------");
            Files.createFile(file, PosixFilePermissions.asFileAttribute(perms));
        } catch (UnsupportedOperationException ignored) {
            Files.createFile(file);
        }
    }

    /** Restricts {@code path} to owner-only POSIX permissions ({@code 0700} for directories, {@code 0600} for files). */
    public static void restrictOwnerOnly(Path path, boolean directory) throws IOException {
        try {
            Set<PosixFilePermission> perms = PosixFilePermissions.fromString(directory ? "rwx------" : "rw-------");
            Files.setPosixFilePermissions(path, perms);
        } catch (UnsupportedOperationException ignored) {
            // Windows / non-POSIX filesystem
        }
    }

    public static Map<String, String> readEnv(Path envFile) throws IOException {
        Map<String, String> values = new LinkedHashMap<>();
        if (!Files.exists(envFile)) {
            return values;
        }
        for (String line : Files.readAllLines(envFile, StandardCharsets.UTF_8)) {
            Matcher matcher = ENV_LINE.matcher(line.trim());
            if (matcher.matches()) {
                values.put(matcher.group(1), unquoteEnvValue(matcher.group(2)));
            }
        }
        return values;
    }

    static String unquoteEnvValue(String raw) {
        String trimmed = raw.trim();
        if (trimmed.length() >= 2 && ((trimmed.startsWith("\"") && trimmed.endsWith("\"")) || (trimmed.startsWith("'") &&
                trimmed.endsWith("'")))) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return trimmed;
    }

    /** 16-char strong password for the local dev DB (used when the user provides none). */
    public static String generateDbPassword() {
        return randomPassword(16);
    }

    static String randomBase64(int byteCount) {
        byte[] bytes = new byte[byteCount];
        RANDOM.nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    static String randomPassword(int length) {
        final String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            builder.append(alphabet.charAt(RANDOM.nextInt(alphabet.length())));
        }
        return builder.toString();
    }
}
