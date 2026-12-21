package com.lesofn.archforge.infrastructure.frame.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.micrometer.observation.ObservationRegistry;
import jakarta.servlet.DispatcherType;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestLogFilterHardeningTest {

    @Test
    void normalizesUnknownHttpMethodsAndMatchesStaticExtensionsBySuffix() {
        assertEquals("GET", RequestLogFilter.normalizeHttpMethod("get"));
        assertEquals("POST", RequestLogFilter.normalizeHttpMethod("POST"));
        assertEquals("UNKNOWN", RequestLogFilter.normalizeHttpMethod("PROPFIND_RANDOM_999"));
        assertEquals("UNKNOWN", RequestLogFilter.normalizeHttpMethod(null));

        assertTrue(RequestLogFilter.isStaticOrSwagger("/assets/logo.png"));
        assertTrue(RequestLogFilter.isStaticOrSwagger("/app.CSS"));
        assertTrue(RequestLogFilter.isStaticOrSwagger("/v3/api-docs"));
        assertFalse(RequestLogFilter.isStaticOrSwagger("/admin/user/list"));
    }

    @Test
    void errorDispatchReusesRequestIdAttribute() throws Exception {
        RequestLogFilter filter = new RequestLogFilter(ObservationRegistry.NOOP, null);
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/boom");
        String[] firstId = new String[1];
        String[] secondId = new String[1];

        filter.doFilter(req, new MockHttpServletResponse(), (r, s) -> firstId[0] = MDC.get("requestId"));

        req.setDispatcherType(DispatcherType.ERROR);
        filter.doFilter(req, new MockHttpServletResponse(), (r, s) -> secondId[0] = MDC.get("requestId"));

        assertEquals(firstId[0], secondId[0]);
    }
}
