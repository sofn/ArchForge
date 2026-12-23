package com.lesofn.archforge.infrastructure.aspect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.infrastructure.annotation.Idempotent;
import com.lesofn.archforge.infrastructure.annotation.IdempotentType;
import com.lesofn.archforge.infrastructure.frame.context.RequestContext;
import com.lesofn.archforge.infrastructure.frame.context.ScopedValueContext;
import com.lesofn.archforge.infrastructure.security.SecurityErrorCode;
import com.lesofn.archforge.infrastructure.security.SecurityException;
import com.lesofn.archforge.infrastructure.security.idempotent.IdempotentProperties;
import java.time.Duration;
import java.util.List;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.mock.web.MockHttpServletRequest;

/** {@code @Idempotent}: the token is spent once; the same call is refused while its key lives. */
@SuppressWarnings("unchecked")
class IdempotentAspectTest {

    private final RedissonClient redisson = mock(RedissonClient.class);
    private final RBucket<String> bucket = mock(RBucket.class);
    private final IdempotentAspect aspect = new IdempotentAspect(redisson, new IdempotentProperties());

    @Idempotent(type = IdempotentType.TOKEN)
    void tokenGuarded() {
    }

    @Idempotent
    void paramGuarded() {
    }

    @Test
    void aTokenIsSpentOnceAndASecondUseIsRefused() throws Throwable {
        when(redisson.<String> getBucket(anyString())).thenReturn(bucket);
        when(bucket.getAndDelete()).thenReturn("1", (String) null);
        ProceedingJoinPoint point = joinPoint("create");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Idempotent-Token", "abc");

        inRequest(request, () -> aspect.around(point, annotation("tokenGuarded")));
        SecurityException refused = assertThrows(SecurityException.class, () -> inRequest(request, () -> aspect.around(
                point, annotation("tokenGuarded"))));

        assertEquals(SecurityErrorCode.IDEMPOTENT_TOKEN_INVALID.getCode(), refused.getErrorInfo().getCode());
        verify(point, times(1)).proceed();
        verify(redisson, times(2)).getBucket(new IdempotentProperties().getTokenPrefix() + "abc");
    }

    @Test
    void aCallWithoutATokenNeverReachesTheMethod() throws Throwable {
        ProceedingJoinPoint point = joinPoint("create");

        SecurityException refused = assertThrows(SecurityException.class, () -> inRequest(new MockHttpServletRequest(),
                () -> aspect.around(point, annotation("tokenGuarded"))));

        assertEquals(SecurityErrorCode.IDEMPOTENT_TOKEN_MISSING.getCode(), refused.getErrorInfo().getCode());
        verify(point, never()).proceed();
    }

    @Test
    void theSameCallIsRefusedWhileItsKeyLives() throws Throwable {
        when(redisson.<String> getBucket(anyString())).thenReturn(bucket);
        when(bucket.setIfAbsent(any(), any(Duration.class))).thenReturn(true, false);
        ProceedingJoinPoint point = joinPoint("create", "same body");

        aspect.around(point, annotation("paramGuarded"));
        SecurityException refused = assertThrows(SecurityException.class, () -> aspect.around(point, annotation(
                "paramGuarded")));

        assertEquals(SecurityErrorCode.IDEMPOTENT_REJECT.getCode(), refused.getErrorInfo().getCode());
        verify(point, times(1)).proceed();
    }

    /**
     * Handlers often take the per-request {@link RequestContext} next to the body. It is a different object on every
     * request, so hashing it would give every request its own key and nothing would ever count as a repeat.
     */
    @Test
    void theRequestContextArgumentIsNotPartOfTheKey() throws Throwable {
        when(redisson.<String> getBucket(anyString())).thenReturn(bucket);
        when(bucket.setIfAbsent(any(), any(Duration.class))).thenReturn(true);

        aspect.around(joinPoint("create", new RequestContext("request-1"), "same body"), annotation("paramGuarded"));
        aspect.around(joinPoint("create", new RequestContext("request-2"), "same body"), annotation("paramGuarded"));

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(redisson, times(2)).getBucket(keys.capture());
        List<String> used = keys.getAllValues();
        assertEquals(used.get(0), used.get(1));
    }

    private static Idempotent annotation(String method) throws NoSuchMethodException {
        return IdempotentAspectTest.class.getDeclaredMethod(method).getAnnotation(Idempotent.class);
    }

    private static ProceedingJoinPoint joinPoint(String method, Object... args) {
        MethodSignature signature = mock(MethodSignature.class);
        when(signature.getDeclaringTypeName()).thenReturn("com.example.OrderController");
        when(signature.getName()).thenReturn(method);
        ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
        when(point.getSignature()).thenReturn(signature);
        when(point.getArgs()).thenReturn(args);
        return point;
    }

    private interface Call {
        void run() throws Throwable;
    }

    private static void inRequest(MockHttpServletRequest request, Call call) throws Exception {
        RequestContext context = new RequestContext("test");
        context.setOriginRequest(request);
        try {
            ScopedValueContext.runInScope(context, () -> {
                try {
                    call.run();
                } catch (Exception e) {
                    throw e;
                } catch (Throwable t) {
                    throw new IllegalStateException(t);
                }
            });
        } catch (SecurityException e) {
            throw e;
        }
    }
}
