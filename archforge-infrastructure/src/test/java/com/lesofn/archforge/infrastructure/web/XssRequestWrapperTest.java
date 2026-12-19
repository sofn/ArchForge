package com.lesofn.archforge.infrastructure.web;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class XssRequestWrapperTest {

    @Test
    void sanitizesAllValuesReturnedByGetHeaders() {
        MockHttpServletRequest raw = new MockHttpServletRequest("GET", "/test");
        raw.addHeader("X-Custom", "<script>alert(1)</script>");
        raw.addHeader("X-Custom", "plain");
        raw.addHeader("X-Custom", "<b>bold</b>");

        XssRequestWrapper wrapper = new XssRequestWrapper(raw);
        Enumeration<String> headers = wrapper.getHeaders("X-Custom");
        List<String> values = new ArrayList<>();
        while (headers.hasMoreElements()) {
            values.add(headers.nextElement());
        }

        assertEquals(List.of("&lt;script&gt;alert(1)&lt;/script&gt;", "plain", "&lt;b&gt;bold&lt;/b&gt;"), values);
    }

    @Test
    void sanitizesSingleHeaderAndParameters() {
        MockHttpServletRequest raw = new MockHttpServletRequest("GET", "/test");
        raw.addHeader("X-Single", "<img>");
        raw.addParameter("q", "<a>");

        XssRequestWrapper wrapper = new XssRequestWrapper(raw);

        assertEquals("&lt;img&gt;", wrapper.getHeader("X-Single"));
        assertEquals("&lt;a&gt;", wrapper.getParameter("q"));
    }
}
