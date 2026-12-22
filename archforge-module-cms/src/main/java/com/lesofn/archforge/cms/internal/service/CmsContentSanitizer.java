package com.lesofn.archforge.cms.internal.service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Strips active HTML elements, inline event handlers, and executable URI schemes from CMS article
 * content while preserving standard Markdown syntax (headings, blockquotes, fenced code blocks,
 * links, and basic prose).
 */
public final class CmsContentSanitizer {

    private static final Pattern DANGEROUS_BLOCK_TAGS = Pattern.compile(
            "(?is)<\\s*(script|style|iframe|object|embed|applet|svg|math|form|noscript)\\b[^>]*>[\\s\\S]*?<\\s*/\\s*\\1\\s*>");

    private static final Pattern DANGEROUS_OPEN_OR_SELF_TAGS = Pattern.compile(
            "(?is)<\\s*(?:/\\s*)?(script|style|iframe|object|embed|applet|svg|math|form|base|meta|link|noscript)\\b[^>]*>");

    private static final Pattern HTML_TAG = Pattern.compile("(?is)<[a-z][a-z0-9:-]*\\b[^<>]*>");

    private static final Pattern INLINE_EVENT_ATTR = Pattern.compile(
            "(?i)\\s+on[a-z0-9_-]+\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+)");

    private static final Pattern DANGEROUS_URI_ATTR = Pattern.compile(
            "(?i)(\\s+(?:href|src|action|formaction|xlink:href|poster|background)\\s*=\\s*)(?:\"(?:\\s*(?:javascript|vbscript|data\\s*:\\s*text/html)[^\"]*)\"|'(?:\\s*(?:javascript|vbscript|data\\s*:\\s*text/html)[^']*)'|(?:javascript|vbscript|data\\s*:\\s*text/html)[^\\s>]*)");

    private static final Pattern MARKDOWN_DANGEROUS_LINK = Pattern.compile(
            "(?i)(\\[[^\\]]*]\\(\\s*)(?:javascript|vbscript|data\\s*:\\s*text/html)([^)]*\\))");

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
                int detected = detectFenceOpen(line);
                if (detected >= 3) {
                    if (!prose.isEmpty()) {
                        result.append(sanitizeProse(prose.toString()));
                        prose.setLength(0);
                    }
                    fenceChar = line.charAt(0);
                    fenceLen = detected;
                    result.append(lineWithBreak);
                } else {
                    prose.append(lineWithBreak);
                }
            } else {
                result.append(lineWithBreak);
                if (isFenceClose(line, fenceChar, fenceLen)) {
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

    private static int detectFenceOpen(String line) {
        if (line.length() < 3) {
            return 0;
        }
        char ch = line.charAt(0);
        if (ch != '`' && ch != '~') {
            return 0;
        }
        int count = 0;
        while (count < line.length() && line.charAt(count) == ch) {
            count++;
        }
        return count >= 3 ? count : 0;
    }

    private static boolean isFenceClose(String line, char fenceChar, int fenceLen) {
        int count = 0;
        while (count < line.length() && line.charAt(count) == fenceChar) {
            count++;
        }
        if (count < fenceLen) {
            return false;
        }
        for (int i = count; i < line.length(); i++) {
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
            cleaned = DANGEROUS_BLOCK_TAGS.matcher(cleaned).replaceAll("");
            cleaned = DANGEROUS_OPEN_OR_SELF_TAGS.matcher(cleaned).replaceAll("");
        } while (!cleaned.equals(previous));

        cleaned = sanitizeHtmlTagAttributes(cleaned);
        cleaned = MARKDOWN_DANGEROUS_LINK.matcher(cleaned).replaceAll("$1#)");
        return cleaned;
    }

    private static String sanitizeHtmlTagAttributes(String input) {
        Matcher tagMatcher = HTML_TAG.matcher(input);
        StringBuilder out = new StringBuilder(input.length());
        int cursor = 0;
        while (tagMatcher.find()) {
            out.append(input, cursor, tagMatcher.start());
            String tag = tagMatcher.group();
            String safeTag = INLINE_EVENT_ATTR.matcher(tag).replaceAll("");
            safeTag = DANGEROUS_URI_ATTR.matcher(safeTag).replaceAll("$1\"#\"");
            out.append(safeTag);
            cursor = tagMatcher.end();
        }
        out.append(input, cursor, input.length());
        return out.toString();
    }
}
