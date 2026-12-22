package com.lesofn.archforge.cms.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CmsContentSanitizerTest {

    @Test
    void stripsActiveHtmlTagsEventHandlersAndDangerousSchemes() {
        String raw = "<p>Hello</p><script>alert(1)</script><iframe src=\"https://evil.test\"></iframe>" +
                "<svg onload=\"alert(2)\"><path d=\"M0 0\"/></svg>" + "<img src=\"x\" onerror=\"alert(3)\">" +
                "<a href=\"javascript:alert(4)\">click</a>" + "[bad](javascript:alert(5))" +
                "<scr<script>ipt>alert(6)</scr</script>ipt>";

        String cleaned = java.util.Objects.requireNonNull(CmsContentSanitizer.sanitize(raw));

        assertTrue(cleaned.contains("<p>Hello</p>"), cleaned);
        assertFalse(cleaned.toLowerCase(java.util.Locale.ROOT).contains("<script"), cleaned);
        assertFalse(cleaned.toLowerCase(java.util.Locale.ROOT).contains("<iframe"), cleaned);
        assertFalse(cleaned.toLowerCase(java.util.Locale.ROOT).contains("<svg"), cleaned);
        assertFalse(cleaned.toLowerCase(java.util.Locale.ROOT).contains("onerror"), cleaned);
        assertFalse(cleaned.toLowerCase(java.util.Locale.ROOT).contains("onload"), cleaned);
        assertFalse(cleaned.toLowerCase(java.util.Locale.ROOT).contains("javascript:"), cleaned);
    }

    @Test
    void preservesMarkdownSyntaxAndFencedCodeBlocks() {
        String md = "# Heading\n\n> A blockquote with a < b\n\n```html\n<script>console.log('demo')</script>\n```\n\n~~~xml\n<svg onload=\"x\"/>\n~~~\n\n[ok](https://example.com)";
        assertEquals(md, CmsContentSanitizer.sanitize(md));
        assertEquals("ab", CmsContentSanitizer.sanitize("ab"));
        assertEquals("", CmsContentSanitizer.sanitize(""));
        assertEquals(null, CmsContentSanitizer.sanitize(null));
    }
}
