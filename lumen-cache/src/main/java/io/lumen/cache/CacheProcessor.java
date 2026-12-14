package io.lumen.cache;

import io.lumen.cache.annotation.CacheEvict;
import io.lumen.cache.annotation.CachePut;
import io.lumen.cache.annotation.Cacheable;
import io.lumen.cache.annotation.Caching;
import io.lumen.cache.operation.CacheOperationSource;
import io.lumen.core.component.LightInstance;
import io.lumen.core.component.processor.LightProcessor;
import io.lumen.core.proxy.ProxyFactory;
import io.lumen.core.util.ReflectionUtil;

import java.util.List;

public class CacheProcessor implements LightProcessor {

    private final CacheManager cacheManager;
    private final CacheKeyGenerator keyGenerator;
    private final CacheOperationSource operationSource = new CacheOperationSource();

    public CacheProcessor(CacheManager cacheManager, CacheKeyGenerator keyGenerator) {
        this.cacheManager = cacheManager;
        this.keyGenerator = keyGenerator;
    }

    @Override
    public Object afterInstantiation(LightInstance light, Object instance) {
        if (!hasCacheAnnotation(instance.getClass())) return instance;

        @SuppressWarnings("unchecked")
        Class<Object> type = (Class<Object>) instance.getClass();
        operationSource.resolveAll(type);
        return ProxyFactory.createDelegatingProxy(type, instance,
                List.of(new CacheInterceptor(instance, cacheManager, keyGenerator, operationSource)));
    }

    private boolean hasCacheAnnotation(Class<?> type) {
        return ReflectionUtil.hasAnnotationInHierarchy(type,
                Cacheable.class, CacheEvict.class, CachePut.class, Caching.class);
    }
}
