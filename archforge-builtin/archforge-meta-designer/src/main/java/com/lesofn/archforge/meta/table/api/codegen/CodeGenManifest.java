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
import java.util.List;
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
    private static final List<String> JAVA_OPERATORS = List.of(">>>=", "<<=", ">>=", ">>>", "...", ">>", "<<", "->",
            "::", "==", "!=", "<=", ">=", "&&", "||", "++", "--", "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=");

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

    /** Java token fingerprint: formatting between tokens is ignored; literals and comments remain exact. */
    public static String fingerprint(String content) {
        return "java-v2:" + digest(javaTokens(content));
    }

    /** Non-Java files retain every byte; their whitespace can be meaningful to SQL, Markdown or frontend code. */
    public static String fingerprint(Path file, String content) {
        return Objects.requireNonNull(file.getFileName(), "Expected a file path").toString().endsWith(".java")
                ? fingerprint(content)
                : "raw-v2:" + digest(content);
    }

    private static String digest(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every JRE", e);
        }
    }

    private static String javaTokens(String content) {
        StringBuilder normalized = new StringBuilder();
        int position = 0;
        while (position < content.length()) {
            char character = content.charAt(position);
            if (Character.isWhitespace(character)) {
                position++;
                continue;
            }
            int end = position + 1;
            if (content.startsWith("//", position)) {
                while (end < content.length() && content.charAt(end) != '\n' && content.charAt(end) != '\r') {
                    end++;
                }
            } else if (content.startsWith("/*", position)) {
                int closing = content.indexOf("*/", position + 2);
                end = closing < 0 ? content.length() : closing + 2;
            } else if (character == '"' || character == '\'') {
                end = literalEnd(content, position);
            } else if (Character.isJavaIdentifierStart(character)) {
                while (end < content.length() && Character.isJavaIdentifierPart(content.charAt(end))) {
                    end++;
                }
            } else if (Character.isDigit(character) || (character == '.' && end < content.length() &&
                    Character.isDigit(content.charAt(end)))) {
                end = numberEnd(content, end);
            } else {
                for (String operator : JAVA_OPERATORS) {
                    if (content.startsWith(operator, position)) {
                        end = position + operator.length();
                        break;
                    }
                }
            }
            String token = content.substring(position, end);
            normalized.append(token.length()).append(':').append(token);
            position = end;
        }
        return normalized.toString();
    }

    private static int literalEnd(String content, int start) {
        String delimiter = content.startsWith("\"\"\"", start) ? "\"\"\"" : String.valueOf(content.charAt(start));
        int position = start + delimiter.length();
        while (position < content.length()) {
            if (content.startsWith(delimiter, position)) {
                return position + delimiter.length();
            }
            position += content.charAt(position) == '\\' ? 2 : 1;
        }
        return content.length();
    }

    private static int numberEnd(String content, int start) {
        int end = start;
        while (end < content.length()) {
            char character = content.charAt(end);
            if (Character.isJavaIdentifierPart(character) || character == '.') {
                end++;
            } else if ((character == '+' || character == '-') && end > 0 &&
                    "eEpP".indexOf(content.charAt(end - 1)) >= 0) {
                end++;
            } else {
                break;
            }
        }
        return end;
    }
}
