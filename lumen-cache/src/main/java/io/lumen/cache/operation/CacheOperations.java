package io.lumen.cache.operation;

import io.lumen.cache.operation.CacheOperation.CacheableOp;
import io.lumen.cache.operation.CacheOperation.EvictOp;
import io.lumen.cache.operation.CacheOperation.PutOp;

import java.util.List;

/** Every cache operation declared on one method, grouped by kind. */
public record CacheOperations(List<CacheableOp> cacheables, List<EvictOp> evicts, List<PutOp> puts) {

    public static final CacheOperations NONE = new CacheOperations(List.of(), List.of(), List.of());

    public CacheOperations {
        cacheables = List.copyOf(cacheables);
        evicts = List.copyOf(evicts);
        puts = List.copyOf(puts);
    }

    public boolean isEmpty() {
        return cacheables.isEmpty() && evicts.isEmpty() && puts.isEmpty();
    }
}
