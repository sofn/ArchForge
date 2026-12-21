package com.lesofn.archforge.starter.lock.aspect;

import com.lesofn.archforge.starter.lock.DistributedLockException;
import com.lesofn.archforge.starter.lock.LockTimeoutStrategy;
import com.lesofn.archforge.starter.lock.annotation.DistributedLock;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.jspecify.annotations.Nullable;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.Ordered;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.core.annotation.Order;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.ParserContext;
import org.springframework.expression.PropertyAccessor;
import org.springframework.expression.TypedValue;
import org.springframework.expression.common.TemplateParserContext;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.DataBindingPropertyAccessor;
import org.springframework.expression.spel.support.SimpleEvaluationContext;

/**
 * AOP aspect for {@link DistributedLock}.
 *
 * <p>
 * Ordered strictly before {@code @Transactional} ({@link Ordered#LOWEST_PRECEDENCE}) so that the
 * distributed lock is acquired before opening a database transaction and released after commit.
 */
@Slf4j
@Aspect
@Order(Ordered.HIGHEST_PRECEDENCE + 100)
public class DistributedLockAspect {

    private static final String LOCK_KEY_PREFIX = "arch:lock:";
    private static final ParserContext TEMPLATE_CONTEXT = new TemplateParserContext("#{", "}");
    private static final PropertyAccessor READ_ONLY_MAP_ACCESSOR = new PropertyAccessor() {
        @Override
        public Class<?>[] getSpecificTargetClasses() {
            return new Class<?>[] {
                    Map.class
            };
        }

        @Override
        public boolean canRead(EvaluationContext context, @Nullable Object target, String name) {
            return target instanceof Map<?, ?> map && map.containsKey(name);
        }

        @Override
        public TypedValue read(EvaluationContext context, @Nullable Object target, String name) {
            if (!(target instanceof Map<?, ?> map)) {
                return TypedValue.NULL;
            }
            return new TypedValue(map.get(name));
        }

        @Override
        public boolean canWrite(EvaluationContext context, @Nullable Object target, String name) {
            return false;
        }

        @Override
        public void write(EvaluationContext context, @Nullable Object target, String name, @Nullable Object newValue) {
            throw new UnsupportedOperationException("Read-only lock SpEL context");
        }
    };

    private final RedissonClient redissonClient;
    private final ExpressionParser parser = new SpelExpressionParser();
    private final ParameterNameDiscoverer nameDiscoverer = new DefaultParameterNameDiscoverer();

    public DistributedLockAspect(RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    @Around("@annotation(distributedLock)")
    public @Nullable Object around(ProceedingJoinPoint joinPoint, DistributedLock distributedLock) throws Throwable {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Class<?> returnType = signature.getReturnType();
        if (distributedLock.timeoutStrategy() == LockTimeoutStrategy.RETURN_NULL && returnType.isPrimitive() &&
                returnType != void.class) {
            throw new DistributedLockException("LockTimeoutStrategy.RETURN_NULL cannot be used on primitive-returning method: " +
                    signature.getMethod());
        }

        String lockKey = distributedLock.lockType().formatKey(LOCK_KEY_PREFIX,
                resolveLockName(joinPoint, distributedLock.name()));
        long waitTime = distributedLock.waitTime();
        long leaseTime = distributedLock.leaseTime();

        RLock lock = distributedLock.lockType().getLock(redissonClient, lockKey);
        boolean acquired = false;

        try {
            acquired = leaseTime <= 0
                    ? lock.tryLock(waitTime, distributedLock.timeUnit())
                    : lock.tryLock(waitTime, leaseTime, distributedLock.timeUnit());
            if (!acquired) {
                return switch (distributedLock.timeoutStrategy()) {
                    case RETURN_NULL -> {
                        log.warn("Lock [{}] not acquired within {} {}, skipping per RETURN_NULL strategy",
                                lockKey, waitTime, distributedLock.timeUnit());
                        yield null;
                    }
                    case FAIL -> throw new DistributedLockException("Failed to acquire distributed lock [" + lockKey +
                            "] within " + waitTime + " " + distributedLock.timeUnit());
                };
            }
            log.debug("Acquired distributed lock [{}]", lockKey);
            return joinPoint.proceed();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DistributedLockException("Lock acquisition interrupted for [" + lockKey + "]", e);
        } finally {
            if (acquired) {
                releaseQuietly(lock, lockKey);
            }
        }
    }

    private void releaseQuietly(RLock lock, String lockKey) {
        try {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
                log.debug("Released distributed lock [{}]", lockKey);
            }
        } catch (RuntimeException e) {
            log.warn("Failed to release distributed lock [{}] (lease may have expired): {}", lockKey, e.getMessage());
        }
    }

    String resolveLockName(ProceedingJoinPoint joinPoint, String expression) {
        if (expression == null || expression.isBlank()) {
            throw new DistributedLockException("Distributed lock name must not be blank");
        }
        String trimmed = expression.trim();
        if (!trimmed.contains("#")) {
            return trimmed;
        }

        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Object target = joinPoint.getTarget();
        Class<?> targetClass = target != null ? AopUtils.getTargetClass(target) : signature.getDeclaringType();
        Method method = AopUtils.getMostSpecificMethod(signature.getMethod(), targetClass);
        String[] paramNames = nameDiscoverer.getParameterNames(method);
        Object[] args = joinPoint.getArgs();

        Map<String, @Nullable Object> rootVars = new HashMap<>();
        EvaluationContext context = SimpleEvaluationContext
                .forPropertyAccessors(DataBindingPropertyAccessor.forReadOnlyAccess(), READ_ONLY_MAP_ACCESSOR)
                .withRootObject(rootVars)
                .build();
        for (int i = 0; i < args.length; i++) {
            context.setVariable("p" + i, args[i]);
            context.setVariable("a" + i, args[i]);
            rootVars.put("p" + i, args[i]);
            rootVars.put("a" + i, args[i]);
        }
        if (paramNames != null) {
            int limit = Math.min(paramNames.length, args.length);
            for (int i = 0; i < limit; i++) {
                context.setVariable(paramNames[i], args[i]);
                rootVars.put(paramNames[i], args[i]);
            }
        }

        Object value;
        try {
            Expression parsed = trimmed.contains("#{")
                    ? parser.parseExpression(trimmed, TEMPLATE_CONTEXT)
                    : parser.parseExpression(trimmed);
            value = parsed.getValue(context);
        } catch (Exception e) {
            throw new DistributedLockException("Failed to evaluate distributed lock SpEL [" + expression + "]", e);
        }
        if (value == null || value.toString().isBlank()) {
            throw new DistributedLockException("Distributed lock SpEL [" + expression + "] resolved to null or blank key");
        }
        return value.toString();
    }
}
