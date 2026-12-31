package com.lesofn.archforge.starter.requestlog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Unit tests for {@link RequestLogFilter}: capture, masking, exclusion and enricher wiring. */
class RequestLogFilterTest {

    private RequestLogProperties properties;
    private List<RequestLogRecord> captured;
    private RequestLogFilter filter;

    @BeforeEach
    void setUp() {
        properties = new RequestLogProperties();
        properties.setIncludeRequestPayload(true);
        properties.setIncludeResponsePayload(true);
        captured = new ArrayList<>();
        @SuppressWarnings("unchecked")
        ObjectProvider<RequestLogEnricher> enrichers = mock(ObjectProvider.class);
        when(enrichers.orderedStream()).thenAnswer(invocation -> Stream.empty());
        filter = new RequestLogFilter(properties, enrichers, captured::add);
    }

    /** The audit IP must not be whatever the client writes into X-Forwarded-For. */
    @Test
    void forgedForwardedForFromAnUntrustedClientIsIgnored() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/demo/list");
        request.setRemoteAddr("203.0.113.7");
        request.addHeader("X-Forwarded-For", "6.6.6.6");
        request.addHeader("X-Real-IP", "6.6.6.6");

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
        });

        assertEquals("203.0.113.7", captured.get(0).getIp());
    }

    /** Behind a trusted proxy the client is the right-most address the proxies did not add themselves. */
    @Test
    void trustedProxyChainResolvesTheRealClient() throws Exception {
        @SuppressWarnings("unchecked")
        ObjectProvider<RequestLogEnricher> none = mock(ObjectProvider.class);
        when(none.orderedStream()).thenReturn(Stream.empty());
        RequestLogFilter behindProxy = new RequestLogFilter(properties, none, captured::add, List.of("10.0.0.2"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/demo/list");
        request.setRemoteAddr("10.0.0.2");
        request.addHeader("X-Forwarded-For", "6.6.6.6, 198.51.100.9");

        behindProxy.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
        });

        // 6.6.6.6 was sent by the client itself; 198.51.100.9 is what the trusted proxy saw
        assertEquals("198.51.100.9", captured.get(0).getIp());
    }

    /**
     * The value regex recursed once per character: a 30 KB base64 captcha image (key contains "captcha") overflowed the
     * stack, turned GET /admin/auth/captchaImage into a 500 and appended an error page to the response.
     */
    @Test
    void longSensitiveValuesAreMaskedWithoutBlowingTheStack() throws Exception {
        String image = "data:image/png;base64," + "A".repeat(40_000);
        String body = "{\"code\":0,\"data\":{\"captchaCodeImg\":\"" + image + "\",\"uuid\":\"k\"}}";
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("GET", "/admin/auth/captchaImage"), response, (req, res) -> {
            res.setContentType("application/json");
            res.getWriter().write(body);
        });

        assertEquals(body, response.getContentAsString());
        String logged = java.util.Objects.requireNonNull(captured.get(0).getResponse());
        assertTrue(logged.contains("\"captchaCodeImg\":\"***\""), logged.substring(0, Math.min(200, logged.length())));
        assertFalse(logged.contains("AAAA"));
    }

    /** An unauthenticated login body made of escape sequences was enough to overflow the stack (DoS, also in prod). */
    @Test
    void escapeHeavyRequestBodiesAreMaskedWithoutBlowingTheStack() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/auth/login");
        request.setContentType("application/json");
        String body = "{\"password\":\"" + "\\\\".repeat(4500) + "A\",\"username\":\"x\"}";
        request.setContent(body.getBytes(StandardCharsets.UTF_8));

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
        });

        String payload = java.util.Objects.requireNonNull(captured.get(0).getPayload());
        assertEquals("{\"password\":\"***\",\"username\":\"x\"}", payload);
    }

    /** One record per request: the /error dispatch that follows a recorded request does not log it again. */
    @Test
    void anErrorDispatchAfterARecordedRequestIsNotRecordedTwice() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/missing");
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> ((HttpServletResponse) res).sendError(404));

        request.setDispatcherType(jakarta.servlet.DispatcherType.ERROR);
        request.setAttribute("jakarta.servlet.error.request_uri", "/missing");
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
        });

        assertEquals(1, captured.size());
        assertEquals(404, captured.get(0).getResponseStatus());
    }

    /** An exception escaping the chain is rendered by the /error dispatch, which records the final status once. */
    @Test
    void anExceptionEscapingTheChainIsRecordedOnceByTheErrorDispatch() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/boom");
        org.junit.jupiter.api.Assertions.assertThrows(jakarta.servlet.ServletException.class, () -> filter.doFilter(request,
                new MockHttpServletResponse(), (req, res) -> {
                    throw new jakarta.servlet.ServletException("boom");
                }));
        assertTrue(captured.isEmpty());

        request.setDispatcherType(jakarta.servlet.DispatcherType.ERROR);
        request.setAttribute("jakarta.servlet.error.request_uri", "/boom");
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> ((HttpServletResponse) res).setStatus(500));

        assertEquals(1, captured.size());
        assertEquals("/boom", captured.get(0).getApi());
        assertEquals(500, captured.get(0).getResponseStatus());
    }

    @Test
    void logsParametersAndJsonResponse() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/demo/list");
        request.setParameter("name", "tom");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            res.setContentType("application/json");
            res.getWriter().write("{\"code\":0}");
        };

        filter.doFilter(request, response, chain);

        assertEquals(1, captured.size());
        RequestLogRecord record = captured.get(0);
        assertEquals("/demo/list", record.getApi());
        assertEquals("GET", record.getMethod());
        assertEquals(200, record.getResponseStatus());
        assertEquals("{\"code\":0}", record.getResponse());
        assertEquals("tom", java.util.Objects.requireNonNull(record.getParameters().get("name"))[0]);
    }

    @Test
    void sensitiveApiOmitsSecretsEvenWhenPayloadLoggingIsEnabled() throws Exception {
        properties.setOmitPayloadPaths(List.of("/admin/auth/totp/verify", "/admin/user/totp/**"));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/user/totp/confirm");
        request.setContentType("application/json");
        request.setContent("{\"code\":\"123456\",\"enrollmentId\":\"fixture-enrollment\"}".getBytes(StandardCharsets.UTF_8));
        request.setParameter("recoveryCode", "fixture-recovery");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            assertTrue(req.getReader().readLine().contains("123456"));
            res.setContentType("application/json");
            res.getWriter().write("{\"recoveryCodes\":[\"fixture-recovery\"]}");
        });
        assertEquals("{\"recoveryCodes\":[\"fixture-recovery\"]}", response.getContentAsString());
        RequestLogRecord record = captured.get(0);
        assertEquals("/admin/user/totp/confirm", record.getApi());
        assertEquals(200, record.getResponseStatus());
        assertTrue(record.getParameters().isEmpty());
        assertEquals("[sensitive API payload omitted]", record.getPayload());
        assertEquals("[sensitive API payload omitted]", record.getResponse());
    }

    @Test
    void masksSensitiveParameterAndJsonBody() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/login");
        request.setContentType("application/json");
        request.setContent("{\"username\":\"u\",\"password\":\"p@ss\"}".getBytes(StandardCharsets.UTF_8));
        request.setParameter("token", "abc123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            res.setContentType("application/json");
            res.getWriter().write("{\"token\":\"t0ken\"}");
        };

        filter.doFilter(request, response, chain);

        RequestLogRecord record = captured.get(0);
        assertEquals("***", java.util.Objects.requireNonNull(record.getParameters().get("token"))[0]);
        assertTrue(java.util.Objects.requireNonNull(record.getPayload()).contains("\"password\":\"***\""));
        assertTrue(java.util.Objects.requireNonNull(record.getResponse()).contains("\"token\":\"***\""));
    }

    /** maskFields used to be exact key names: "token" never matched "accessToken", so login sessions leaked into info.log. */
    @Test
    void masksCredentialVariantsByKeyFragment() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/admin/auth/login");
        request.setContentType("application/json");
        request.setContent(("{\"username\":\"u\",\"newPassword\":\"n1\",\"confirm_password\":\"n1\"," +
                "\"captchaCode\":\"1234\",\"clientSecret\":\"cs\",\"api_key\":\"ak\",\"idCard\":\"110101\"}")
                .getBytes(StandardCharsets.UTF_8));
        request.setParameter("access_token", "AT-9");
        request.setParameter("page", "2");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            res.setContentType("application/json");
            res.getWriter().write("{\"code\":0,\"data\":{\"accessToken\":\"AT-1\",\"refreshToken\":\"RT-1\"," +
                    "\"id_token\":\"IT-1\",\"userId\":7,\"nickname\":\"Tom\"}}");
        };

        filter.doFilter(request, response, chain);

        RequestLogRecord record = captured.get(0);
        String payload = java.util.Objects.requireNonNull(record.getPayload());
        String body = java.util.Objects.requireNonNull(record.getResponse());
        for (String secret : List.of("n1", "1234", "\"cs\"", "\"ak\"", "110101")) {
            assertFalse(payload.contains(secret), secret + " leaked: " + payload);
        }
        for (String secret : List.of("AT-1", "RT-1", "IT-1")) {
            assertFalse(body.contains(secret), secret + " leaked: " + body);
        }
        assertTrue(payload.contains("\"username\":\"u\""), payload);
        assertTrue(body.contains("\"userId\":7") && body.contains("\"nickname\":\"Tom\""), body);
        assertEquals("***", java.util.Objects.requireNonNull(record.getParameters().get("access_token"))[0]);
        assertEquals("2", java.util.Objects.requireNonNull(record.getParameters().get("page"))[0]);
    }

    @Test
    void masksCredentialVariantsInFormBodies() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/password");
        request.setContentType("text/plain");
        request.setContent("username=u&newPassword=zzz&refresh_token=rrr&user[password]=nested&user%5Btoken%5D=enc"
                .getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
        });

        String payload = java.util.Objects.requireNonNull(captured.get(0).getPayload());
        assertFalse(payload.contains("zzz") || payload.contains("rrr") || payload.contains("nested") || payload.contains("enc"),
                payload);
        assertTrue(payload.contains("username=u"), payload);
    }

    /** M9: JSON arrays/objects under sensitive keys and unicode-escaped keys are masked; payload capture defaults off. */
    @Test
    void masksSensitiveJsonArraysObjectsUnicodeKeysAndDefaultsPayloadsOff() throws Exception {
        RequestLogProperties defaults = new RequestLogProperties();
        assertFalse(defaults.isIncludeRequestPayload());
        assertFalse(defaults.isIncludeResponsePayload());

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/m9");
        request.setContentType("application/json");
        request.setContent(("{\"tokens\":[\"t1\",\"t2\"],\"apiKey\":{\"value\":\"k1\"}," +
                "\"\\u0070assword\":\"unicodePass\",\"ok\":\"visible\"}")
                .getBytes(StandardCharsets.UTF_8));
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
        });

        String payload = java.util.Objects.requireNonNull(captured.get(0).getPayload());
        assertFalse(payload.contains("t1"), payload);
        assertFalse(payload.contains("k1"), payload);
        assertFalse(payload.contains("unicodePass"), payload);
        assertTrue(payload.contains("\"ok\":\"visible\""), payload);
    }

    /** M10: realIp supports CIDR trusted-proxies and ignores forged non-IP X-Real-IP values. */
    @Test
    void realIpSupportsCidrAndRejectsNonIpHeaders() throws Exception {
        @SuppressWarnings("unchecked")
        ObjectProvider<RequestLogEnricher> none = mock(ObjectProvider.class);
        when(none.orderedStream()).thenAnswer(invocation -> Stream.empty());
        RequestLogFilter cidrFilter = new RequestLogFilter(properties, none, captured::add, List.of("10.0.0.0/8"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/cidr");
        request.setRemoteAddr("10.12.34.56");
        request.addHeader("X-Forwarded-For", "198.51.100.42, 10.99.0.1");

        cidrFilter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
        });
        assertEquals("198.51.100.42", captured.get(0).getIp());

        MockHttpServletRequest badHeaderReq = new MockHttpServletRequest("GET", "/bad-ip");
        badHeaderReq.setRemoteAddr("10.12.34.56");
        badHeaderReq.addHeader("X-Real-IP", "not-an-ip\r\ninjected");
        cidrFilter.doFilter(badHeaderReq, new MockHttpServletResponse(), (req, res) -> {
        });
        assertEquals("10.12.34.56", captured.get(1).getIp());
    }

    @Test
    void oversizedPayloadsAreOmittedNeverLoggedUnmasked() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/import");
        request.setContentType("application/json");
        String huge = "{\"password\":\"s3cr3t\",\"blob\":\"" + "x".repeat(200_000) + "\"}";
        request.setContent(huge.getBytes(StandardCharsets.UTF_8));

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
        });

        String payload = java.util.Objects.requireNonNull(captured.get(0).getPayload());
        assertEquals("[" + huge.length() + " chars omitted]", payload);
        assertFalse(payload.contains("s3cr3t"));
    }

    @Test
    void requestBodyRemainsReadableDownstream() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/echo");
        request.setContentType("application/json");
        request.setContent("{\"a\":1}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        String[] downstreamBody = new String[1];
        FilterChain chain = (req, res) -> downstreamBody[0] = new String(req.getInputStream()
                .readAllBytes(), StandardCharsets.UTF_8);

        filter.doFilter(request, response, chain);

        assertEquals("{\"a\":1}", downstreamBody[0]);
        assertEquals("{\"a\":1}", captured.get(0).getPayload());
    }

    @Test
    void excludedPathBypassesLogging() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v3/api-docs/all");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
        };

        filter.doFilter(request, response, chain);

        assertTrue(captured.isEmpty());
    }

    @Test
    void nonJsonResponseSkipsBody() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/page");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            res.setContentType("text/html");
            res.getWriter().write("<html/>");
        };

        filter.doFilter(request, response, chain);

        RequestLogRecord record = captured.get(0);
        assertFalse(record.isWriteBody());
        assertEquals("", record.getResponse());
    }

    @Test
    void errorDispatchUsesOriginalUri() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/error");
        request.setAttribute("jakarta.servlet.error.request_uri", "/real/path");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> ((HttpServletResponse) res).setStatus(
                HttpServletResponse.SC_INTERNAL_SERVER_ERROR);

        filter.doFilter(request, response, chain);

        assertEquals("/real/path", captured.get(0).getApi());
        assertEquals(500, captured.get(0).getResponseStatus());
    }

    @Test
    void enricherBackfillsContextFields() throws Exception {
        @SuppressWarnings("unchecked")
        ObjectProvider<RequestLogEnricher> enrichers = mock(ObjectProvider.class);
        when(enrichers.orderedStream()).thenReturn(Stream.of((record, req) -> record.setUid(42L)));
        RequestLogFilter enriched = new RequestLogFilter(properties, enrichers, captured::add);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/demo");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
        };

        enriched.doFilter(request, response, chain);

        assertEquals(42L, captured.get(0).getUid());
    }

    @Test
    void payloadSanitizesTabsAndNewlines() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/multi");
        request.setContentType("application/json");
        request.setContent("{\n\t\"a\":\t1\n}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
        };

        filter.doFilter(request, response, chain);

        String payload = captured.get(0).getPayload();
        assertFalse(java.util.Objects.requireNonNull(payload).contains("\t"));
        assertFalse(payload.contains("\n"));
        assertTrue(payload.contains("\"a\": 1"));
    }

    @Test
    void noRequestBodyLeavesPayloadNull() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/empty");
        request.setContentType("application/json");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
        };

        filter.doFilter(request, response, chain);

        assertNull(captured.get(0).getPayload());
    }

    /** H1: WebUtils.getNativeResponse must unwrap RequestLogResponseWrapper without StackOverflowError. */
    @Test
    void responseWrapperUnwrapsToUnderlyingNativeResponse() {
        MockHttpServletResponse inner = new MockHttpServletResponse();
        RequestLogResponseWrapper wrapper = new RequestLogResponseWrapper(inner);

        MockHttpServletResponse unwrapped = org.springframework.web.util.WebUtils.getNativeResponse(
                wrapper, MockHttpServletResponse.class);
        assertEquals(inner, unwrapped);
    }

    /** H2: Oversized request body stays bounded in heap while downstream reads the complete stream. */
    @Test
    void oversizedRequestRemainsBoundedAndReadableDownstream() throws Exception {
        properties.setMaxCaptureBytes(2048);
        String body = "{\"data\":\"" + "z".repeat(10_000) + "\"}";
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/upload-text");
        request.setContentType("text/plain");
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        String[] downstream = new String[1];

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> downstream[0] = new String(req.getInputStream()
                .readAllBytes(), StandardCharsets.UTF_8));

        assertEquals(body, downstream[0]);
        String payload = java.util.Objects.requireNonNull(captured.get(0).getPayload());
        assertTrue(payload.contains("omitted"), payload);
        assertFalse(payload.contains("zzzz"));
    }

    /** H2: TeePrintWriter captures char[] writes and response wrapper skips buffering binary streams. */
    @Test
    void responseWrapperCapturesCharArrayWritesAndSkipsBinaryBuffering() throws Exception {
        MockHttpServletResponse jsonRes = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest("GET", "/char-array"), jsonRes, (req, res) -> {
            res.setContentType("application/json");
            char[] chars = "{\"ok\":true}".toCharArray();
            res.getWriter().write(chars, 0, chars.length);
        });
        assertEquals("{\"ok\":true}", captured.get(0).getResponse());

        MockHttpServletResponse binRes = new MockHttpServletResponse();
        RequestLogResponseWrapper wrapper = new RequestLogResponseWrapper(binRes, 2048);
        wrapper.setContentType("application/octet-stream");
        wrapper.getOutputStream().write(new byte[8192]);
        assertEquals(0, wrapper.toByteArray().length);
        assertEquals(8192, binRes.getContentAsByteArray().length);
    }

    /** H5: CR/LF/TAB in query parameters and User-Agent must not inject forged lines or columns. */
    @Test
    void queryParamsAndHeadersAreSanitizedAgainstLogInjection() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/search");
        request.setParameter("q\tcol", "hello\r\nFAKE_LOG\tcolumn");
        request.addHeader("User-Agent", "UA\twith\r\ninjection");

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
        });

        String line = captured.get(0).toString();
        assertFalse(line.contains("\n"), line);
        assertFalse(line.contains("\r"), line);
        // RequestLogRecord has 13 fixed tab-separated fields -> exactly 12 tabs
        long tabCount = line.chars().filter(c -> c == '\t').count();
        assertEquals(12, tabCount, "Unexpected TSV columns in: " + line);
    }
}
