package com.lesofn.archforge.meta.table.api.codegen;

import com.lesofn.archforge.meta.table.api.errors.MetaTableException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import tools.jackson.databind.json.JsonMapper;

/**
 * What the generator last wrote into a module: one fingerprint per file. A later run compares the file on disk with
 * it — equal means nobody touched the file since, so it may be regenerated (ADR-0017).
 */
public record CodeGenManifest(String generator, Map<String, String> files) {

    public static final String LOCATION = ".archforge/codegen.json";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public static CodeGenManifest read(Path projectRoot, Path moduleDir) {
        Path file = resolveManifestFile(projectRoot, moduleDir);
        if (!Files.isRegularFile(file)) {
            return new CodeGenManifest("", Map.of());
        }
        try {
            Map<?, ?> raw = JSON.readValue(Files.readString(file, StandardCharsets.UTF_8), Map.class);
            Map<String, String> files = new TreeMap<>();
            Object rawFiles = raw.get("files");
            if (rawFiles instanceof Map<?, ?> entries) {
                entries.forEach((path, fingerprint) -> files.put(String.valueOf(path), String.valueOf(fingerprint)));
            }
            return new CodeGenManifest(String.valueOf(raw.get("generator")), files);
        } catch (IOException | RuntimeException e) {
            throw new MetaTableException("Unreadable codegen manifest: " + file, e);
        }
    }

    public void write(Path projectRoot, Path moduleDir) {
        Path file = resolveManifestFile(projectRoot, moduleDir);
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("generator", generator);
        document.put("files", new TreeMap<>(files));
        try {
            Files.createDirectories(Objects.requireNonNull(file.getParent()));
            Files.writeString(file, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(document) + "\n",
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new MetaTableException("Failed to write codegen manifest: " + file, e);
        }
    }

    private static Path resolveManifestFile(Path projectRoot, Path moduleDir) {
        Path root = projectRoot.toAbsolutePath().normalize();
        Path dir = moduleDir.toAbsolutePath().normalize();
        if (!dir.startsWith(root) || dir.equals(root)) {
            throw new MetaTableException("Codegen output directory must be inside project root: " + moduleDir);
        }
        Path file = dir.resolve(LOCATION).normalize();
        if (!file.startsWith(root)) {
            throw new MetaTableException("Codegen manifest escapes project root: " + file);
        }
        return file;
    }

    /**
     * SHA-256 (hex) of the content with all whitespace removed: a formatter run does not make a file "modified".
     * The heuristic also ignores whitespace edits inside string literals — acceptable for scaffolded files.
     */
    public static String fingerprint(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content.replaceAll("\\s+", "").getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every JRE", e);
        }
    }
}
