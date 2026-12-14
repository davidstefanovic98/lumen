package io.lumen.cache;

import java.lang.reflect.Method;

/**
 * Generates the key for a cache operation that declares no {@code key} expression.
 *
 * <p>Register one as a light (a {@code @Component}, or a {@code @Light} factory) to replace
 * {@link SimpleKeyGenerator} for every {@code @Cacheable}/{@code @CacheEvict}/{@code @CachePut}
 * without an explicit key; {@code LumenCacheModule} detects it the same way it detects a
 * user-supplied {@link CacheManager}. An explicit {@code key} expression always wins over the
 * generator.
 */
public interface CacheKeyGenerator {

    /**
     * @param target the light whose method is being called (the real instance, not its proxy)
     * @param method the called method
     * @param params the call's arguments
     */
    Object generate(Object target, Method method, Object... params);
}
