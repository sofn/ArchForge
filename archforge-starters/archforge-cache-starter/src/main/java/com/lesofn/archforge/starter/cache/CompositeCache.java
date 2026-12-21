package com.lesofn.archforge.starter.cache;

import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import org.springframework.cache.Cache;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Composite Cache: L1 (Caffeine) + L2 (Redis).
 *
 * <p>
 * Reads go L1 -> L2; a miss in L1 but hit in L2 promotes the value back to L1.
 * Writes go L2 -> L1, then broadcast an L1 invalidation so other instances reload
 * from L2 lazily. When running inside an active Spring transaction (where L2 uses
 * {@code transactionAware()}), L1 mutations and peer broadcasts are deferred to
 * {@code afterCommit()} so rolled-back writes never pollute L1 and peers never reload
 * uncommitted L2 state.
 */
public class CompositeCache implements Cache {

    private final String name;
    private final @Nullable Cache l1Cache;
    private final @Nullable Cache l2Cache;
    private final @Nullable CacheSyncBroadcaster broadcaster;

    public CompositeCache(String name, @Nullable Cache l1Cache, @Nullable Cache l2Cache,
            @Nullable CacheSyncBroadcaster broadcaster) {
        this.name = name;
        this.l1Cache = l1Cache;
        this.l2Cache = l2Cache;
        this.broadcaster = broadcaster;
    }

    private void runAfterCommitOrNow(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private void broadcastEvict(Object key) {
        if (broadcaster != null && l1Cache != null) {
            broadcaster.broadcastEvict(name, key);
        }
    }

    private void broadcastClear() {
        if (broadcaster != null && l1Cache != null) {
            broadcaster.broadcastClear(name);
        }
    }

    @Override
    public String getName() { return name; }

    @Override
    public Object getNativeCache() { return this; }

    @Override
    public @Nullable ValueWrapper get(Object key) {
        if (l1Cache != null) {
            ValueWrapper wrapper = l1Cache.get(key);
            if (wrapper != null) {
                return wrapper;
            }
        }
        if (l2Cache != null) {
            ValueWrapper wrapper = l2Cache.get(key);
            if (wrapper != null) {
                if (l1Cache != null) {
                    l1Cache.put(key, wrapper.get());
                }
                return wrapper;
            }
        }
        return null;
    }

    @Override
    public <T> @Nullable T get(Object key, @Nullable Class<T> type) {
        if (l1Cache != null) {
            T value = l1Cache.get(key, type);
            if (value != null) {
                return value;
            }
        }
        if (l2Cache != null) {
            T value = l2Cache.get(key, type);
            if (value != null) {
                if (l1Cache != null) {
                    l1Cache.put(key, value);
                }
                return value;
            }
        }
        return null;
    }

    @Override
    public <T> @Nullable T get(Object key, Callable<T> valueLoader) {
        if (l2Cache == null && l1Cache != null) {
            return l1Cache.get(key, valueLoader);
        }
        if (l1Cache != null) {
            ValueWrapper wrapper = l1Cache.get(key);
            if (wrapper != null) {
                @SuppressWarnings("unchecked")
                T value = (T) wrapper.get();
                return value;
            }
        }
        if (l2Cache != null) {
            ValueWrapper l2Wrapper = l2Cache.get(key);
            if (l2Wrapper != null) {
                @SuppressWarnings("unchecked")
                T value = (T) l2Wrapper.get();
                if (l1Cache != null) {
                    l1Cache.put(key, value);
                }
                return value;
            }
        }
        T loaded;
        try {
            loaded = valueLoader.call();
        } catch (Exception e) {
            throw new ValueRetrievalException(key, valueLoader, e);
        }
        put(key, loaded);
        return loaded;
    }

    @Override
    public void put(Object key, @Nullable Object value) {
        // L2 (RedisCache) disables caching null values: evict stale L2 entry on null instead
        // of triggering IllegalArgumentException, while L1 still caches the null sentinel.
        if (l2Cache != null) {
            if (value != null) {
                l2Cache.put(key, value);
            } else {
                l2Cache.evict(key);
            }
        }
        runAfterCommitOrNow(() -> {
            if (l1Cache != null) {
                l1Cache.put(key, value);
            }
            broadcastEvict(key);
        });
    }

    @Override
    public @Nullable ValueWrapper putIfAbsent(Object key, @Nullable Object value) {
        if (l2Cache != null && value != null) {
            ValueWrapper existing = l2Cache.putIfAbsent(key, value);
            if (existing != null) {
                if (l1Cache != null) {
                    l1Cache.put(key, existing.get());
                }
                return existing;
            }
            runAfterCommitOrNow(() -> {
                if (l1Cache != null) {
                    l1Cache.put(key, value);
                }
                broadcastEvict(key);
            });
            return null;
        }
        if (l1Cache != null) {
            ValueWrapper existing = l1Cache.putIfAbsent(key, value);
            if (existing != null) {
                return existing;
            }
            runAfterCommitOrNow(() -> broadcastEvict(key));
            return null;
        }
        return null;
    }

    @Override
    public void evict(Object key) {
        if (l2Cache != null) {
            l2Cache.evict(key);
        }
        runAfterCommitOrNow(() -> {
            if (l1Cache != null) {
                l1Cache.evict(key);
            }
            broadcastEvict(key);
        });
    }

    @Override
    public boolean evictIfPresent(Object key) {
        boolean evicted = false;
        if (l2Cache != null) {
            evicted = l2Cache.evictIfPresent(key);
        }
        if (l1Cache != null && !TransactionSynchronizationManager.isSynchronizationActive()) {
            evicted = l1Cache.evictIfPresent(key) || evicted;
            broadcastEvict(key);
            return evicted;
        }
        runAfterCommitOrNow(() -> {
            if (l1Cache != null) {
                l1Cache.evictIfPresent(key);
            }
            broadcastEvict(key);
        });
        return evicted;
    }

    @Override
    public void clear() {
        if (l2Cache != null) {
            l2Cache.clear();
        }
        runAfterCommitOrNow(() -> {
            if (l1Cache != null) {
                l1Cache.clear();
            }
            broadcastClear();
        });
    }

    @Override
    public boolean invalidate() {
        boolean invalidated = false;
        if (l2Cache != null) {
            invalidated = l2Cache.invalidate();
        }
        if (l1Cache != null && !TransactionSynchronizationManager.isSynchronizationActive()) {
            invalidated = l1Cache.invalidate() || invalidated;
            broadcastClear();
            return invalidated;
        }
        runAfterCommitOrNow(() -> {
            if (l1Cache != null) {
                l1Cache.invalidate();
            }
            broadcastClear();
        });
        return invalidated;
    }
}
