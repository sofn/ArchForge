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

    private static final Pattern FENCED_CODE_BLOCK = Pattern.compile("(?m)^(`{3,}|~{3,})[^\\n]*\\n[\\s\\S]*?^\\1[ \\t]*$");

    private static final Pattern DANGEROUS_BLOCK_TAGS = Pattern.compile(
            "(?is)<\\s*(script|style|iframe|object|embed|applet|svg|math|form|noscript)\\b[^>]*>[\\s\\S]*?<\\s*/\\s*\\1\\s*>");

    private static final Pattern DANGEROUS_OPEN_OR_SELF_TAGS = Pattern.compile(
            "(?is)<\\s*/?\\s*(script|style|iframe|object|embed|applet|svg|math|form|base|meta|link|noscript)\\b[^>]*>");

    private static final Pattern HTML_TAG = Pattern.compile("(?is)<[a-z][a-z0-9:-]*(\\s+[^<>]*)?>");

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
        Matcher codeMatcher = FENCED_CODE_BLOCK.matcher(content);
        StringBuilder result = new StringBuilder(content.length());
        int lastEnd = 0;
        while (codeMatcher.find()) {
            result.append(sanitizeProse(content.substring(lastEnd, codeMatcher.start())));
            result.append(codeMatcher.group());
            lastEnd = codeMatcher.end();
        }
        result.append(sanitizeProse(content.substring(lastEnd)));
        return result.toString();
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
