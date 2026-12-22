package com.lesofn.archforge.cms.internal.service;

import java.util.Locale;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Strips active HTML elements, inline event handlers, and executable URI schemes from CMS article
 * content while preserving standard Markdown syntax (headings, blockquotes, fenced code blocks,
 * links, and basic prose).
 *
 * <p>
 * Uses linear-time character scanning for fenced code blocks and HTML tags so untrusted input
 * cannot trigger polynomial regex backtracking (ReDoS).
 */
public final class CmsContentSanitizer {

    private static final Set<String> DANGEROUS_BLOCK_TAGS = Set.of(
            "script", "style", "iframe", "object", "embed", "applet", "svg", "math", "form", "noscript");

    private static final Set<String> DANGEROUS_SINGLE_TAGS = Set.of("base", "meta", "link");

    private static final Set<String> URI_ATTR_NAMES = Set.of(
            "href", "src", "action", "formaction", "xlink:href", "poster", "background");

    private CmsContentSanitizer() {
    }

    public static @Nullable String sanitize(@Nullable String content) {
        if (content == null || content.isEmpty()) {
            return content;
        }
        StringBuilder result = new StringBuilder(content.length());
        StringBuilder prose = new StringBuilder();
        char fenceChar = 0;
        int fenceLen = 0;

        int pos = 0;
        int length = content.length();
        while (pos < length) {
            int lineEnd = content.indexOf('\n', pos);
            int nextPos = lineEnd == -1 ? length : lineEnd + 1;
            String lineWithBreak = content.substring(pos, nextPos);
            String line = lineEnd == -1 ? lineWithBreak : lineWithBreak.substring(0, lineWithBreak.length() - 1);

            if (fenceChar == 0) {
                char first = line.isEmpty() ? 0 : line.charAt(0);
                int run = (first == '`' || first == '~') ? countLeading(line, first) : 0;
                if (run >= 3) {
                    if (!prose.isEmpty()) {
                        result.append(sanitizeProse(prose.toString()));
                        prose.setLength(0);
                    }
                    fenceChar = first;
                    fenceLen = run;
                    result.append(lineWithBreak);
                } else {
                    prose.append(lineWithBreak);
                }
            } else {
                result.append(lineWithBreak);
                int run = countLeading(line, fenceChar);
                if (run >= fenceLen && isOnlyTrailingWhitespace(line, run)) {
                    fenceChar = 0;
                    fenceLen = 0;
                }
            }
            pos = nextPos;
        }
        if (!prose.isEmpty()) {
            result.append(sanitizeProse(prose.toString()));
        }
        return result.toString();
    }

    private static int countLeading(String line, char target) {
        int count = 0;
        while (count < line.length() && line.charAt(count) == target) {
            count++;
        }
        return count;
    }

    private static boolean isOnlyTrailingWhitespace(String line, int start) {
        for (int i = start; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c != ' ' && c != '\t' && c != '\r') {
                return false;
            }
        }
        return true;
    }

    private static String sanitizeProse(String segment) {
        if (segment.isEmpty()) {
            return segment;
        }
        String cleaned = segment;
        String previous;
        // Iterate until stable so nested constructs like <scr<script>ipt> cannot re-form dangerous tags
        do {
            previous = cleaned;
            cleaned = stripDangerousHtmlLinear(cleaned);
        } while (!cleaned.equals(previous));

        return sanitizeMarkdownLinks(cleaned);
    }

    private static String sanitizeMarkdownLinks(String input) {
        int len = input.length();
        StringBuilder out = new StringBuilder(len);
        int i = 0;
        while (i < len) {
            int marker = input.indexOf("](", i);
            if (marker < 0) {
                out.append(input, i, len);
                break;
            }
            int close = input.indexOf(')', marker + 2);
            if (close < 0) {
                out.append(input, i, len);
                break;
            }
            String url = input.substring(marker + 2, close);
            if (isDangerousUri(url)) {
                out.append(input, i, marker + 2).append("#)");
            } else {
                out.append(input, i, close + 1);
            }
            i = close + 1;
        }
        return out.toString();
    }

    private static String stripDangerousHtmlLinear(String input) {
        int len = input.length();
        StringBuilder out = new StringBuilder(len);
        int i = 0;
        while (i < len) {
            int lt = input.indexOf('<', i);
            if (lt < 0) {
                out.append(input, i, len);
                break;
            }
            out.append(input, i, lt);
            int gt = findTagEnd(input, lt + 1);
            if (gt < 0) {
                out.append('<');
                i = lt + 1;
                continue;
            }
            String rawInner = input.substring(lt + 1, gt);
            String trimmed = rawInner.trim();
            boolean closing = trimmed.startsWith("/");
            String afterSlash = closing ? trimmed.substring(1).trim() : trimmed;
            String tagName = readTagName(afterSlash);
            if (tagName.isEmpty()) {
                out.append('<');
                i = lt + 1;
                continue;
            }
            String lowerTag = tagName.toLowerCase(Locale.ROOT);
            if (DANGEROUS_BLOCK_TAGS.contains(lowerTag)) {
                i = closing ? gt + 1 : skipUntilClosingTag(input, gt + 1, lowerTag);
                continue;
            }
            if (DANGEROUS_SINGLE_TAGS.contains(lowerTag)) {
                i = gt + 1;
                continue;
            }
            if (closing) {
                out.append(input, lt, gt + 1);
            } else {
                String attrPart = afterSlash.substring(tagName.length());
                out.append('<').append(tagName).append(sanitizeAttributes(attrPart)).append('>');
            }
            i = gt + 1;
        }
        return out.toString();
    }

    private static int findTagEnd(String input, int from) {
        char quote = 0;
        for (int i = from; i < input.length(); i++) {
            char c = input.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '<') {
                return -1;
            } else if (c == '>') {
                return i;
            }
        }
        return -1;
    }

    private static int skipUntilClosingTag(String input, int from, String lowerTag) {
        int len = input.length();
        int i = from;
        while (i < len) {
            int lt = input.indexOf('<', i);
            if (lt < 0) {
                return from;
            }
            int gt = findTagEnd(input, lt + 1);
            if (gt < 0) {
                i = lt + 1;
                continue;
            }
            String trimmed = input.substring(lt + 1, gt).trim();
            if (trimmed.startsWith("/")) {
                String name = readTagName(trimmed.substring(1).trim()).toLowerCase(Locale.ROOT);
                if (lowerTag.equals(name)) {
                    return gt + 1;
                }
            }
            i = gt + 1;
        }
        return from;
    }

    private static String readTagName(String s) {
        if (s.isEmpty() || !isAsciiLetter(s.charAt(0))) {
            return "";
        }
        int end = 1;
        while (end < s.length()) {
            char c = s.charAt(end);
            if (isAsciiLetter(c) || (c >= '0' && c <= '9') || c == '-' || c == ':') {
                end++;
            } else {
                break;
            }
        }
        return s.substring(0, end);
    }

    private static String sanitizeAttributes(String attrs) {
        if (attrs.isEmpty()) {
            return attrs;
        }
        StringBuilder out = new StringBuilder(attrs.length());
        int len = attrs.length();
        int i = 0;
        while (i < len) {
            int wsStart = i;
            while (i < len && Character.isWhitespace(attrs.charAt(i))) {
                i++;
            }
            if (i >= len) {
                out.append(attrs, wsStart, len);
                break;
            }
            if (attrs.charAt(i) == '/') {
                out.append(attrs, wsStart, i + 1);
                i++;
                continue;
            }
            int nameStart = i;
            while (i < len && !Character.isWhitespace(attrs.charAt(i)) && attrs.charAt(i) != '=' && attrs.charAt(i) != '/') {
                i++;
            }
            String name = attrs.substring(nameStart, i);
            int afterName = i;
            while (i < len && Character.isWhitespace(attrs.charAt(i))) {
                i++;
            }
            String valueRaw = null;
            int tokenEnd = afterName;
            if (i < len && attrs.charAt(i) == '=') {
                i++;
                while (i < len && Character.isWhitespace(attrs.charAt(i))) {
                    i++;
                }
                if (i < len && (attrs.charAt(i) == '"' || attrs.charAt(i) == '\'')) {
                    char q = attrs.charAt(i);
                    int valStart = i + 1;
                    int close = attrs.indexOf(q, valStart);
                    int valEnd = close < 0 ? len : close;
                    valueRaw = attrs.substring(valStart, valEnd);
                    tokenEnd = close < 0 ? len : close + 1;
                } else {
                    int valStart = i;
                    while (i < len && !Character.isWhitespace(attrs.charAt(i))) {
                        i++;
                    }
                    valueRaw = attrs.substring(valStart, i);
                    tokenEnd = i;
                }
                i = tokenEnd;
            } else {
                i = afterName;
            }

            String lowerName = name.toLowerCase(Locale.ROOT);
            if (lowerName.startsWith("on")) {
                continue;
            }
            if (valueRaw != null && URI_ATTR_NAMES.contains(lowerName) && isDangerousUri(valueRaw)) {
                out.append(attrs, wsStart, nameStart).append(name).append("=\"#\"");
            } else {
                out.append(attrs, wsStart, tokenEnd);
            }
        }
        return out.toString();
    }

    private static boolean isDangerousUri(String value) {
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("javascript:") || normalized.startsWith("vbscript:")) {
            return true;
        }
        if (normalized.startsWith("data:")) {
            String afterData = normalized.substring("data:".length()).trim();
            return afterData.startsWith("text/html");
        }
        return false;
    }

    private static boolean isAsciiLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }
}
