package io.lumen.cache;

import io.lumen.cache.annotation.Cacheable;
import io.lumen.core.component.LightContainer;
import io.lumen.core.context.DefaultApplicationContext;
import io.lumen.core.context.Environment;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;

class LumenCacheModuleTest {

    public static class PrefixKeyGenerator implements CacheKeyGenerator {
        @Override
        public Object generate(Object target, Method method, Object... params) {
            return "custom:" + params[0];
        }
    }

    public static class Service {
        @Cacheable("items")
        public String get(Long id) {
            return "item-" + id;
        }
    }

    // Registered as an external instance: a class/factory light isn't visible to a module's init()
    // yet (container.hasLight() only sees external instances before initialize()) - tracked in
    // ROADMAP.md's patch table, to be fixed once in lumen-core for every module that does this.
    @Test
    void userKeyGeneratorLight_replacesTheDefault() {
        LightContainer container = containerWithEnvironment();
        container.registerExternalInstance(PrefixKeyGenerator.class, new PrefixKeyGenerator());
        container.register(Service.class);

        new LumenCacheModule().init(container);
        container.initialize();
        container.getLight(Service.class).get(1L);

        CacheManager cacheManager = container.getLight(CacheManager.class);
        assertNotNull(cacheManager.getCache("items").get("custom:1"));
        assertEquals(1, container.getLights(CacheKeyGenerator.class).size(), "no default registered beside it");
    }

    @Test
    void withoutUserLights_registersDefaults() {
        LightContainer container = containerWithEnvironment();

        new LumenCacheModule().init(container);

        assertInstanceOf(SimpleCacheManager.class, container.getLight(CacheManager.class));
        assertInstanceOf(SimpleKeyGenerator.class, container.getLight(CacheKeyGenerator.class));
    }

    private static LightContainer containerWithEnvironment() {
        LightContainer container = new DefaultApplicationContext().getLightContainer();
        if (!container.hasLight(Environment.class)) {
            container.registerExternalInstance(Environment.class, new Environment());
        }
        return container;
    }
}
