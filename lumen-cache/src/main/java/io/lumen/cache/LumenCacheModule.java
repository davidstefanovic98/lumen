package io.lumen.cache;

import io.lumen.core.LumenModule;
import io.lumen.core.annotation.Order;
import io.lumen.core.component.LightContainer;
import io.lumen.core.context.Environment;

import java.util.function.Supplier;

@Order(-1)
public class LumenCacheModule implements LumenModule {

    @Override
    public void init(LightContainer container, String... basePackages) {
        CacheManager cacheManager = userLightOrDefault(container, CacheManager.class, SimpleCacheManager::new);
        CacheKeyGenerator keyGenerator =
                userLightOrDefault(container, CacheKeyGenerator.class, SimpleKeyGenerator::new);

        Environment env = container.getLight(Environment.class);
        int proxyOrder = env.getProperty("lumen.cache.proxy-order", Integer.class, -1);

        container.addPostProcessor(new CacheProcessor(cacheManager, keyGenerator), proxyOrder);
    }

    /** The user's light of {@code type} if one is registered, else a default registered as one. */
    private static <T> T userLightOrDefault(LightContainer container, Class<T> type, Supplier<? extends T> fallback) {
        if (container.hasLight(type)) {
            return container.getLight(type);
        }
        T instance = fallback.get();
        container.registerExternalInstance(type, instance);
        return instance;
    }
}
