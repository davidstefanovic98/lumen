package io.lumen.cache;

import java.lang.reflect.Method;

/**
 * Default {@link CacheKeyGenerator}, the same as Spring's: the key is the arguments, and only
 * the arguments. No arguments is {@link SimpleKey#EMPTY}; a single non-null, non-array argument
 * is the key itself; anything else is a {@link SimpleKey} over all of them.
 *
 * <p>The method is deliberately not part of the key. A default-key {@code @CacheEvict} or
 * {@code @CachePut} has to address the entry a {@code @Cacheable} on a <em>different</em>
 * method stored ({@code delete(id)} evicting what {@code findById(id)} cached), which is
 * impossible if the method name is in the key. The flip side, as in Spring: two methods that
 * share a cache and are called with equal arguments share an entry, so give such methods
 * separate caches or explicit keys.
 */
public class SimpleKeyGenerator implements CacheKeyGenerator {

    @Override
    public Object generate(Object target, Method method, Object... params) {
        if (params.length == 0) {
            return SimpleKey.EMPTY;
        }
        if (params.length == 1 && params[0] != null && !params[0].getClass().isArray()) {
            return params[0];
        }
        return new SimpleKey(params);
    }
}
