package com.lesofn.archforge.starter.lock.aspect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.starter.lock.DistributedLockException;
import com.lesofn.archforge.starter.lock.LockTimeoutStrategy;
import com.lesofn.archforge.starter.lock.annotation.DistributedLock;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.core.annotation.Order;

class DistributedLockAspectTest {

    static class SampleService {

        @DistributedLock(name = "order:#{#id}")
        public String templateHash(Long id) {
            return "ok-" + id;
        }

        @DistributedLock(name = "order:#{id}")
        public String templateBare(Long id) {
            return "ok-" + id;
        }

        @DistributedLock(name = "'order:' + #p0")
        public String positional(Long id) {
            return "ok-" + id;
        }

        @DistributedLock(name = "primitive:key", timeoutStrategy = LockTimeoutStrategy.RETURN_NULL)
        public int primitiveReturn() {
            return 42;
        }

        @DistributedLock(name = "static:key")
        public String staticKey() {
            return "ok";
        }
    }

    @Test
    void aspectIsOrderedStrictlyBeforeTransactional() {
        Order order = AnnotationUtils.findAnnotation(DistributedLockAspect.class, Order.class);
        assertTrue(order != null && order.value() < Ordered.LOWEST_PRECEDENCE);
    }

    @Test
    void resolvesTemplateAndPositionalSpelAndFailsFastOnErrorsOrTypeAccess() throws Exception {
        DistributedLockAspect aspect = new DistributedLockAspect(mock(RedissonClient.class));
        SampleService target = new SampleService();

        Method m1 = SampleService.class.getMethod("templateHash", Long.class);
        ProceedingJoinPoint jp1 = mockJoinPoint(target, m1, new Object[] {
                42L
        });
        assertEquals("order:42", aspect.resolveLockName(jp1, "order:#{#id}"));
        assertEquals("order:42", aspect.resolveLockName(jp1, "order:#{id}"));
        assertEquals("order:42", aspect.resolveLockName(jp1, "'order:' + #p0"));

        // Must NOT silently fall back to literal expression on parse error or null or type invocation
        assertThrows(DistributedLockException.class, () -> aspect.resolveLockName(jp1, "order:#{invalid syntax +++}"));
        assertThrows(DistributedLockException.class, () -> aspect.resolveLockName(jp1, "#missingVar"));
        assertThrows(DistributedLockException.class,
                () -> aspect.resolveLockName(jp1, "#{T(java.lang.Runtime).getRuntime()}"));
        assertThrows(DistributedLockException.class, () -> aspect.resolveLockName(jp1, "   "));
    }

    @Test
    void rejectsReturnNullOnPrimitiveReturnType() throws Exception {
        DistributedLockAspect aspect = new DistributedLockAspect(mock(RedissonClient.class));
        SampleService target = new SampleService();
        Method m = SampleService.class.getMethod("primitiveReturn");
        DistributedLock ann = java.util.Objects.requireNonNull(m.getAnnotation(DistributedLock.class));
        ProceedingJoinPoint jp = mockJoinPoint(target, m, new Object[0]);

        assertThrows(DistributedLockException.class, () -> aspect.around(jp, ann));
    }

    @Test
    void restoresInterruptFlagWhenInterrupted() throws Exception {
        RedissonClient client = mock(RedissonClient.class);
        RLock lock = mock(RLock.class);
        when(client.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), any(TimeUnit.class))).thenThrow(new InterruptedException("interrupted"));

        DistributedLockAspect aspect = new DistributedLockAspect(client);
        SampleService target = new SampleService();
        Method m = SampleService.class.getMethod("staticKey");
        DistributedLock ann = java.util.Objects.requireNonNull(m.getAnnotation(DistributedLock.class));
        ProceedingJoinPoint jp = mockJoinPoint(target, m, new Object[0]);

        try {
            assertThrows(DistributedLockException.class, () -> aspect.around(jp, ann));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted(); // clear interrupt flag for test worker
        }
    }

    @Test
    void unlockFailureDoesNotMaskBusinessException() throws Throwable {
        RedissonClient client = mock(RedissonClient.class);
        RLock lock = mock(RLock.class);
        when(client.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        doThrow(new IllegalMonitorStateException("lease expired")).when(lock).unlock();

        DistributedLockAspect aspect = new DistributedLockAspect(client);
        SampleService target = new SampleService();
        Method m = SampleService.class.getMethod("staticKey");
        DistributedLock ann = java.util.Objects.requireNonNull(m.getAnnotation(DistributedLock.class));
        ProceedingJoinPoint jp = mockJoinPoint(target, m, new Object[0]);
        when(jp.proceed()).thenThrow(new IllegalStateException("business-failure"));

        IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> aspect.around(jp, ann));
        assertEquals("business-failure", thrown.getMessage());
    }

    private static ProceedingJoinPoint mockJoinPoint(Object target, Method method, Object[] args) {
        ProceedingJoinPoint jp = mock(ProceedingJoinPoint.class);
        MethodSignature sig = mock(MethodSignature.class);
        when(jp.getSignature()).thenReturn(sig);
        when(jp.getTarget()).thenReturn(target);
        when(jp.getArgs()).thenReturn(args);
        when(sig.getMethod()).thenReturn(method);
        when(sig.getReturnType()).thenReturn(method.getReturnType());
        when(sig.getDeclaringType()).thenReturn(method.getDeclaringClass());
        return jp;
    }
}
