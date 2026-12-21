package com.lesofn.archforge.server.web.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class WebSecurityHeadersFilterTest {

    @Test
    void setsBaselineSecurityHeadersAndHstsOnlyInProd() throws Exception {
        MockEnvironment devEnv = new MockEnvironment().withProperty("spring.profiles.active", "dev");
        WebSecurityHeadersFilter devFilter = new WebSecurityHeadersFilter(devEnv);
        MockHttpServletResponse devRes = new MockHttpServletResponse();
        devFilter.doFilter(new MockHttpServletRequest("GET", "/web/articles"), devRes, (req, res) -> {
        });

        assertEquals("nosniff", devRes.getHeader("X-Content-Type-Options"));
        assertEquals("DENY", devRes.getHeader("X-Frame-Options"));
        assertEquals("strict-origin-when-cross-origin", devRes.getHeader("Referrer-Policy"));
        assertEquals("default-src 'none'; frame-ancestors 'none'", devRes.getHeader("Content-Security-Policy"));
        assertNull(devRes.getHeader("Strict-Transport-Security"));

        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");
        WebSecurityHeadersFilter prodFilter = new WebSecurityHeadersFilter(prodEnv);
        MockHttpServletResponse prodRes = new MockHttpServletResponse();
        prodFilter.doFilter(new MockHttpServletRequest("GET", "/web/articles"), prodRes, (req, res) -> {
        });
        assertEquals("max-age=31536000; includeSubDomains", prodRes.getHeader("Strict-Transport-Security"));
    }
}
