package com.lesofn.archforge.infrastructure.auth.service;

import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

/** Serializes credential changes and token issuance for the same user across both servers. */
@Service
@RequiredArgsConstructor
public class SessionTokenCoordinator {
    private final RedissonClient redisson;

    public <T> T withUserLock(Long userId, Supplier<T> action) {
        RLock lock = redisson.getLock("archforge:auth:user:" + userId);
        try {
            if (!lock.tryLock(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Account session operation is busy");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Account session operation interrupted", interrupted);
        }
        try {
            return action.get();
        } finally {
            lock.unlock();
        }
    }
}
