package io.lumen.cache.operation;

import io.lumen.cache.annotation.CacheEvict;
import io.lumen.cache.annotation.CachePut;
import io.lumen.cache.annotation.Cacheable;

import java.util.List;

/**
 * One cache annotation on a method, normalized. {@code @Cacheable}, {@code @CacheEvict} and
 * {@code @CachePut} each become one operation, whether declared directly or inside
 * {@code @Caching}, so there is exactly one place that executes each kind (see
 * {@code CacheInterceptor}).
 */
public sealed interface CacheOperation {

    List<String> cacheNames();

    CacheKeyExpression key();

    record CacheableOp(List<String> cacheNames, CacheKeyExpression key) implements CacheOperation {
        static CacheableOp of(Cacheable ann) {
            return new CacheableOp(List.of(ann.value()), CacheKeyExpression.parse(ann.key()));
        }
    }

    record EvictOp(List<String> cacheNames, CacheKeyExpression key, boolean allEntries, boolean beforeInvocation)
            implements CacheOperation {
        static EvictOp of(CacheEvict ann) {
            return new EvictOp(List.of(ann.value()), CacheKeyExpression.parse(ann.key()),
                    ann.allEntries(), ann.beforeInvocation());
        }
    }

    record PutOp(List<String> cacheNames, CacheKeyExpression key) implements CacheOperation {
        static PutOp of(CachePut ann) {
            return new PutOp(List.of(ann.value()), CacheKeyExpression.parse(ann.key()));
        }
    }
}
