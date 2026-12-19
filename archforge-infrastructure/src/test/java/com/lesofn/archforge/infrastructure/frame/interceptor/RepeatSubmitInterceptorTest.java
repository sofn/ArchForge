package com.lesofn.archforge.infrastructure.frame.interceptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.common.spring.SpringContextHolder;
import com.lesofn.archforge.infrastructure.annotation.RepeatSubmit;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.infrastructure.db.redis.RedisUtil;
import com.lesofn.archforge.infrastructure.frame.context.RequestContext;
import com.lesofn.archforge.infrastructure.frame.context.ScopedValueContext;
import com.lesofn.archforge.infrastructure.frame.filter.RepeatableRequestWrapper;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

/**
 * Verifies {@link RepeatSubmitInterceptor}: atomic Redis claim via {@code setIfAbsent}, body fingerprinting across
 * stacked servlet wrappers, and per-client-IP isolation for anonymous callers.
 */
class RepeatSubmitInterceptorTest {

    private final RedisUtil redisUtil = mock(RedisUtil.class);
    private final RepeatSubmitInterceptor interceptor = new RepeatSubmitInterceptor(redisUtil, new ArchForgeProperties());
    private final SpringContextHolder contextHolder = new SpringContextHolder();

    @BeforeEach
    void bindMessageSource() {
        StaticApplicationContext ctx = new StaticApplicationContext();
        ctx.refresh();
        contextHolder.setApplicationContext(ctx);
    }

    @AfterEach
    void clearMessageSource() {
        contextHolder.destroy();
    }

    @RepeatSubmit
    @SuppressWarnings("unused")
    public void submit() {
    }

    @Test
    void fingerprintsTheJsonBodyThroughStackedWrappersAndClaimsAtomically() throws Exception {
        Set<String> claimedKeys = ConcurrentHashMap.newKeySet();
        when(redisUtil.setIfAbsent(anyString(), any(), anyLong(), eq(TimeUnit.MILLISECONDS)))
                .thenAnswer(inv -> claimedKeys.add(inv.getArgument(0)));

        HandlerMethod handler = new HandlerMethod(this, RepeatSubmitInterceptorTest.class.getMethod("submit"));

        HttpServletRequestWrapper firstA = wrappedJsonPost("/admin/demo", "{\"title\":\"a\"}", "tok-1", "10.0.0.1");
        HttpServletRequestWrapper secondA = wrappedJsonPost("/admin/demo", "{\"title\":\"a\"}", "tok-1", "10.0.0.1");
        HttpServletRequestWrapper firstB = wrappedJsonPost("/admin/demo", "{\"title\":\"b\"}", "tok-1", "10.0.0.1");

        assertTrue(interceptor.preHandle(firstA, new MockHttpServletResponse(), handler));
        assertFalse(interceptor.preHandle(secondA, new MockHttpServletResponse(), handler),
                "identical JSON body within the interval must be rejected atomically");
        assertTrue(interceptor.preHandle(firstB, new MockHttpServletResponse(), handler),
                "a different JSON body must produce a distinct fingerprint and pass");
    }

    @Test
    void isolatesAnonymousRequestsByResolvedClientIp() throws Exception {
        when(redisUtil.setIfAbsent(anyString(), any(), anyLong(), eq(TimeUnit.MILLISECONDS))).thenReturn(true);
        HandlerMethod handler = new HandlerMethod(this, RepeatSubmitInterceptorTest.class.getMethod("submit"));

        HttpServletRequestWrapper req1 = wrappedJsonPost("/web/submit", "{\"k\":1}", null, "127.0.0.1");
        HttpServletRequestWrapper req2 = wrappedJsonPost("/web/submit", "{\"k\":1}", null, "127.0.0.1");

        RequestContext ctx1 = new RequestContext("req-1");
        ctx1.setIp("203.0.113.10");
        ScopedValueContext.runInScope(ctx1, () -> assertTrue(interceptor.preHandle(req1, new MockHttpServletResponse(),
                handler)));

        RequestContext ctx2 = new RequestContext("req-2");
        ctx2.setIp("203.0.113.20");
        ScopedValueContext.runInScope(ctx2, () -> assertTrue(interceptor.preHandle(req2, new MockHttpServletResponse(),
                handler)));

        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(redisUtil, org.mockito.Mockito.times(2))
                .setIfAbsent(keyCaptor.capture(), any(), anyLong(), eq(TimeUnit.MILLISECONDS));
        List<String> keys = keyCaptor.getAllValues();
        assertEquals(2, keys.size());
        assertNotEquals(keys.get(0), keys.get(1), "anonymous requests from different client IPs must not share a key");
        assertTrue(keys.get(0).contains("ip:203.0.113.10"));
        assertTrue(keys.get(1).contains("ip:203.0.113.20"));
    }

    private static HttpServletRequestWrapper wrappedJsonPost(
            String uri, String body, @Nullable String authHeader, String remoteAddr) throws Exception {
        MockHttpServletRequest raw = new MockHttpServletRequest("POST", uri);
        raw.setContentType("application/json");
        raw.setContent(body.getBytes(StandardCharsets.UTF_8));
        raw.setRemoteAddr(remoteAddr);
        if (authHeader != null) {
            raw.addHeader("Authorization", authHeader);
        }
        return new HttpServletRequestWrapper(new RepeatableRequestWrapper(raw));
    }
}
