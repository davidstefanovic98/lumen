package io.lumen.cache.operation;

import io.lumen.cache.annotation.CacheEvict;
import io.lumen.cache.annotation.CachePut;
import io.lumen.cache.annotation.Cacheable;
import io.lumen.cache.annotation.Caching;
import io.lumen.cache.operation.CacheOperation.CacheableOp;
import io.lumen.cache.operation.CacheOperation.EvictOp;
import io.lumen.cache.operation.CacheOperation.PutOp;
import io.lumen.core.util.ReflectionUtil;
import io.lumen.gleam.ParseException;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Resolves a method's cache annotations into {@link CacheOperations}, once per method.
 *
 * <p>Direct annotations and {@code @Caching}'s members are collected together: a method with
 * {@code @Cacheable} and {@code @CacheEvict} gets both, as in Spring. Annotations are looked up
 * on the method and the same method in superclasses ({@link ReflectionUtil#findAnnotation}).
 * Key expressions are parsed here, so {@link #resolveAll(Class)} at proxy creation turns a
 * malformed key into a startup failure naming the method instead of a failure on first call.
 */
public class CacheOperationSource {

    private final ConcurrentMap<Method, CacheOperations> cache = new ConcurrentHashMap<>();

    public CacheOperations getOperations(Method method) {
        return cache.computeIfAbsent(method, CacheOperationSource::resolve);
    }

    /** Resolves every public method of {@code type}, failing fast on an invalid declaration. */
    public void resolveAll(Class<?> type) {
        for (Method method : type.getMethods()) {
            if (method.getDeclaringClass() != Object.class) getOperations(method);
        }
    }

    private static CacheOperations resolve(Method method) {
        List<Cacheable> cacheables = new ArrayList<>();
        List<CacheEvict> evicts = new ArrayList<>();
        List<CachePut> puts = new ArrayList<>();

        addIfPresent(cacheables, ReflectionUtil.findAnnotation(method, Cacheable.class));
        addIfPresent(evicts, ReflectionUtil.findAnnotation(method, CacheEvict.class));
        addIfPresent(puts, ReflectionUtil.findAnnotation(method, CachePut.class));
        Caching caching = ReflectionUtil.findAnnotation(method, Caching.class);
        if (caching != null) {
            cacheables.addAll(Arrays.asList(caching.cacheable()));
            evicts.addAll(Arrays.asList(caching.evict()));
            puts.addAll(Arrays.asList(caching.put()));
        }
        if (cacheables.isEmpty() && evicts.isEmpty() && puts.isEmpty()) return CacheOperations.NONE;

        try {
            return new CacheOperations(
                    cacheables.stream().map(CacheableOp::of).toList(),
                    evicts.stream().map(EvictOp::of).toList(),
                    puts.stream().map(PutOp::of).toList());
        } catch (ParseException e) {
            throw new IllegalStateException("Invalid cache key expression on "
                    + ReflectionUtil.getUserClass(method.getDeclaringClass()).getSimpleName() + "."
                    + method.getName() + "(): " + e.getMessage(), e);
        }
    }

    private static <A> void addIfPresent(List<A> list, A annotation) {
        if (annotation != null) list.add(annotation);
    }
}
