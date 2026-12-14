package io.lumen.cache;

import io.lumen.cache.operation.CacheOperation;
import io.lumen.cache.operation.CacheOperation.CacheableOp;
import io.lumen.cache.operation.CacheOperation.EvictOp;
import io.lumen.cache.operation.CacheOperation.PutOp;
import io.lumen.cache.operation.CacheOperationSource;
import io.lumen.cache.operation.CacheOperations;
import io.lumen.core.interceptor.MethodInterceptor;
import io.lumen.core.interceptor.MethodInvocation;
import io.lumen.core.logging.Logger;
import io.lumen.core.logging.LoggerFactory;
import io.lumen.core.util.ReflectionUtil;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * Applies a method's cache operations around the call. Every combination (one annotation,
 * several, or {@code @Caching}) runs through the same sequence, in Spring's order:
 *
 * <ol>
 *   <li>{@code @CacheEvict(beforeInvocation = true)}</li>
 *   <li>look up each {@code @Cacheable}; the first compatible hit wins</li>
 *   <li>on a hit with no {@code @CachePut}, return it without invoking; otherwise invoke</li>
 *   <li>store the result: in every {@code @Cacheable} cache if nothing hit, and in every
 *       {@code @CachePut} cache</li>
 *   <li>{@code @CacheEvict} after invocation (also on a cache hit; not if the method threw)</li>
 * </ol>
 */
public class CacheInterceptor implements MethodInterceptor {

    private static final Logger logger = LoggerFactory.getLogger(CacheInterceptor.class);

    private final Object target;
    private final CacheManager cacheManager;
    private final CacheKeyGenerator keyGenerator;
    private final CacheOperationSource operationSource;

    /**
     * @param target the real light the proxy delegates to, handed to the key generator and used
     *               as the root object of key expressions
     */
    public CacheInterceptor(Object target, CacheManager cacheManager, CacheKeyGenerator keyGenerator,
                            CacheOperationSource operationSource) {
        this.target = target;
        this.cacheManager = cacheManager;
        this.keyGenerator = keyGenerator;
        this.operationSource = operationSource;
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        Method method = invocation.getMethod();
        CacheOperations ops = operationSource.getOperations(method);
        if (ops.isEmpty()) return invocation.proceed();
        Object[] args = invocation.getArguments();

        for (EvictOp evict : ops.evicts()) {
            if (evict.beforeInvocation()) evict(evict, method, args);
        }

        Cache.ValueWrapper hit = findCached(ops, method, args);

        Object result;
        if (hit != null && ops.puts().isEmpty()) {
            result = hit.get();
        } else {
            result = invocation.proceed();
            if (hit == null) {
                for (CacheableOp cacheable : ops.cacheables()) put(cacheable, method, args, result);
            }
            for (PutOp put : ops.puts()) put(put, method, args, result);
        }

        for (EvictOp evict : ops.evicts()) {
            if (!evict.beforeInvocation()) evict(evict, method, args);
        }
        return result;
    }

    private Cache.ValueWrapper findCached(CacheOperations ops, Method method, Object[] args) {
        for (CacheableOp cacheable : ops.cacheables()) {
            Object key = key(cacheable, method, args);
            for (String name : cacheable.cacheNames()) {
                Cache cache = cacheManager.getCache(name);
                Cache.ValueWrapper cached = cache.get(key);
                if (cached == null) continue;
                Object value = cached.get();
                if (value == null || ReflectionUtil.wrapperFor(method.getReturnType()).isInstance(value)) {
                    return cached;
                }
                // Another method shares this cache and key, so the entry isn't ours: returning it
                // would be a ClassCastException at the call site. Treat it as a miss.
                logger.warn("Cache '{}' key '{}': stored {} is incompatible with {}.{}() return type {} " +
                                "— possible key collision; evicting stale entry and re-invoking",
                        name, key, value.getClass().getSimpleName(),
                        ReflectionUtil.getUserClass(target.getClass()).getSimpleName(), method.getName(),
                        method.getReturnType().getSimpleName());
                cache.evict(key);
            }
        }
        return null;
    }

    private void put(CacheOperation op, Method method, Object[] args, Object result) {
        Object key = key(op, method, args);
        forEachCache(op, cache -> cache.put(key, result));
    }

    private void evict(EvictOp op, Method method, Object[] args) {
        if (op.allEntries()) {
            forEachCache(op, Cache::clear);
        } else {
            Object key = key(op, method, args);
            forEachCache(op, cache -> cache.evict(key));
        }
    }

    private Object key(CacheOperation op, Method method, Object[] args) {
        return op.key().resolve(keyGenerator, target, method, args);
    }

    private void forEachCache(CacheOperation op, Consumer<Cache> action) {
        for (String name : op.cacheNames()) action.accept(cacheManager.getCache(name));
    }
}
