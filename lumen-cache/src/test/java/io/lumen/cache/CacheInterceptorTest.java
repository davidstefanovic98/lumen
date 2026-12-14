package io.lumen.cache;

import io.lumen.cache.annotation.CacheEvict;
import io.lumen.cache.annotation.CachePut;
import io.lumen.cache.annotation.Cacheable;
import io.lumen.cache.annotation.Caching;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CacheInterceptorTest {

    private SimpleCacheManager cacheManager;
    private CountingService proxy;
    private CountingService delegate;

    @BeforeEach
    void setUp() {
        cacheManager = new SimpleCacheManager();
        delegate = new CountingService();
        proxy = cached(delegate, cacheManager);
    }

    // --- @Cacheable ---

    @Test
    void cacheableMissCallsMethod() {
        String result = proxy.findById(1L);
        assertEquals("item-1", result);
        assertEquals(1, delegate.callCount);
    }

    @Test
    void cacheableHitSkipsMethod() {
        proxy.findById(1L);
        proxy.findById(1L);
        assertEquals(1, delegate.callCount);
    }

    @Test
    void cacheableKeyIsolatesEntries() {
        proxy.findById(1L);
        proxy.findById(2L);
        proxy.findById(1L);
        proxy.findById(2L);
        assertEquals(2, delegate.callCount); // each id called once
    }

    @Test
    void cacheableNoArgMethodCachedByMethodName() {
        proxy.findAll();
        proxy.findAll();
        assertEquals(1, delegate.callCount);
    }

    @Test
    void cacheableStoresNullResult() {
        proxy.findNullable(99L); // returns null
        proxy.findNullable(99L);
        assertEquals(1, delegate.callCount); // null was cached, not re-fetched
    }

    // --- @CacheEvict ---

    @Test
    void cacheEvictAllEntriesClearsCache() {
        proxy.findById(1L);
        proxy.findById(2L);
        proxy.evictAll();
        proxy.findById(1L);
        proxy.findById(2L);
        assertEquals(4, delegate.callCount);
    }

    @Test
    void cacheEvictByKeyRemovesOnlyThatEntry() {
        proxy.findById(1L);
        proxy.findById(2L);
        proxy.evictById(1L);
        proxy.findById(1L); // cache miss — re-fetched
        proxy.findById(2L); // cache hit — not re-fetched
        assertEquals(3, delegate.callCount);
    }

    @Test
    void cacheEvictBeforeInvocationRunsBeforeMethod() {
        proxy.findById(1L); // warm up cache
        proxy.evictBeforeInvocation(); // clears before running
        proxy.findById(1L); // cache miss → call
        assertEquals(2, delegate.callCount);
    }

    // --- @Caching ---

    @Test
    void caching_evictMultipleCaches_allEntriesTrue() {
        var svc = new CachingService();
        var proxy = cached(svc, new SimpleCacheManager());

        proxy.findTask(1L);    // warms "tasks"
        proxy.findProject(1L); // warms "projects"
        proxy.saveTask();      // @Caching(evict = {@CacheEvict("tasks"), @CacheEvict("projects")})
        proxy.findTask(1L);    // miss → re-invoked
        proxy.findProject(1L); // miss → re-invoked

        assertEquals(2, svc.findTaskCount,    "tasks cache must have been cleared by @Caching evict");
        assertEquals(2, svc.findProjectCount, "projects cache must have been cleared by @Caching evict");
    }

    @Test
    void caching_evictMultipleNamesInOneAnnotation() {
        var svc = new CachingService();
        var proxy = cached(svc, new SimpleCacheManager());

        proxy.findTask(1L);
        proxy.findProject(1L);
        proxy.saveTaskEvictBoth(); // @Caching(evict = @CacheEvict({"tasks","projects"}, allEntries=true))
        proxy.findTask(1L);
        proxy.findProject(1L);

        assertEquals(2, svc.findTaskCount);
        assertEquals(2, svc.findProjectCount);
    }

    @Test
    void caching_cacheableHitSkipsInvocation() {
        var svc = new CachingService();
        var proxy = cached(svc, new SimpleCacheManager());

        proxy.findTaskCacheable(1L); // miss — invoked, stored
        proxy.findTaskCacheable(1L); // hit — not invoked

        assertEquals(1, svc.findTaskCount);
    }

    @Test
    void caching_mixedEvictAndCacheable() {
        var svc = new CachingService();
        var proxy = cached(svc, new SimpleCacheManager());

        // Prime the cacheable cache
        proxy.findTaskCacheable(5L);
        assertEquals(1, svc.findTaskCount);

        // update() uses @Caching: evicts "tasks-backup" AND puts into "tasks" cache
        proxy.updateTask(5L, "updated");
        String result = proxy.findTaskCacheable(5L); // should hit "tasks" cache with new value
        assertEquals("updated-task-5", result);
        assertEquals(1, svc.findTaskCount, "findTaskCacheable must not be re-invoked — @CachePut in @Caching updated the cache");
    }

    // --- fixtures ---

    static class CachingService {
        int findTaskCount = 0;
        int findProjectCount = 0;

        @Cacheable(value = "tasks", key = "#id")
        public String findTask(Long id) {
            findTaskCount++;
            return "task-" + id;
        }

        @Cacheable(value = "tasks", key = "#id")
        public String findTaskCacheable(Long id) {
            findTaskCount++;
            return "task-" + id;
        }

        @Cacheable(value = "projects", key = "#id")
        public String findProject(Long id) {
            findProjectCount++;
            return "project-" + id;
        }

        @Caching(evict = {
            @CacheEvict(value = "tasks", allEntries = true),
            @CacheEvict(value = "projects", allEntries = true)
        })
        public void saveTask() {}

        @Caching(evict = @CacheEvict(value = {"tasks", "projects"}, allEntries = true))
        public void saveTaskEvictBoth() {}

        @Caching(
            evict = @CacheEvict(value = "tasks-backup", allEntries = true),
            put   = @CachePut(value = "tasks", key = "#id")
        )
        public String updateTask(Long id, String name) {
            return name + "-task-" + id;
        }
    }

    // --- key collision guard ---

    @Test
    void explicitKeyCollision_typeMismatch_evictsAndReInvokes() {
        // Two methods share the same cache name and both use key="#id"/"#projectId"
        // which resolve to the same Long value. The second call must not throw
        // ClassCastException — it must detect the type mismatch, evict, and re-invoke.
        var collisionDelegate = new CollisionService();
        var collisionProxy = cached(collisionDelegate, new SimpleCacheManager());

        // Warm cache: stores String under key Long(1)
        String str = collisionProxy.findById(1L);
        assertEquals("entity-1", str);
        assertEquals(1, collisionDelegate.findByIdCount);

        // Same cache, same key value → stored type is String, expected List → mismatch
        List<String> list = collisionProxy.findByProject(1L);
        assertEquals(List.of("project-1"), list);
        assertEquals(1, collisionDelegate.findByProjectCount, "findByProject must be called once after evicting the mismatched entry");
    }

    @Test
    void explicitKeyCollision_reverseOrder_typeMismatch_evictsAndReInvokes() {
        var collisionDelegate = new CollisionService();
        var collisionProxy = cached(collisionDelegate, new SimpleCacheManager());

        // Warm cache: stores List under key Long(1)
        collisionProxy.findByProject(1L);
        assertEquals(1, collisionDelegate.findByProjectCount);

        // Now findById expects String but cache holds List → mismatch → re-invoke
        String result = collisionProxy.findById(1L);
        assertEquals("entity-1", result);
        assertEquals(1, collisionDelegate.findByIdCount, "findById must be called once after evicting the mismatched entry");
    }

    @Test
    void primitiveReturnType_incompatibleCachedValue_evictsAndReInvokes() {
        // Before fix: isCompatibleReturnType(long.class, "entity-1") returned true,
        // causing ClassCastException at the call site when the JVM tried to unbox a String to long.
        var delegate = new PrimitiveCollisionService();
        var proxy = cached(delegate, new SimpleCacheManager());

        proxy.findString(1L);             // stores "entity-1" under key Long(1)
        long result = proxy.findLong(1L); // same cache + key, long return — must evict & re-invoke
        assertEquals(1L, result);
        assertEquals(1, delegate.findLongCount, "type mismatch must be detected, entry evicted, method re-invoked");
    }

    @Test
    void defaultKey_isTheArgumentsOnly_soMethodsSharingACacheShareAnEntry() {
        // Spring semantics: the method is not part of the default key. Two no-arg methods on
        // one cache address the same entry; separate caches or explicit keys keep them apart.
        var noKeyDelegate = new NoExplicitKeyService();
        var noKeyProxy = cached(noKeyDelegate, new SimpleCacheManager());

        assertEquals("cfg", noKeyProxy.getConfig());
        assertEquals("cfg", noKeyProxy.getSettings()); // same cache, same (empty) key

        assertEquals(1, noKeyDelegate.getConfigCount);
        assertEquals(0, noKeyDelegate.getSettingsCount);
    }

    // --- default key: evict/put reach the entry @Cacheable stored ---

    @Test
    void defaultKeyEvict_removesEntryCachedByAnotherMethod() {
        var svc = new DefaultKeyService();
        var p = cached(svc, new SimpleCacheManager());

        p.get(1L);
        p.get(2L);
        p.delete(1L);   // @CacheEvict("items"), no key
        p.get(1L);      // evicted → re-invoked
        p.get(2L);      // untouched → hit

        assertEquals(3, svc.getCount);
    }

    @Test
    void defaultKeyPut_updatesEntryCachedByAnotherMethod() {
        var svc = new DefaultKeyService();
        var p = cached(svc, new SimpleCacheManager());

        p.get(1L);
        p.refresh(1L);  // @CachePut("items"), no key → stores "fresh-1" under key 1L

        assertEquals("fresh-1", p.get(1L));
        assertEquals(1, svc.getCount);
    }

    @Test
    void defaultKey_equalArgumentsHit_byEqualsNotToString() {
        var svc = new DefaultKeyService();
        var p = cached(svc, new SimpleCacheManager());

        p.find(new Criteria("a"), 1);
        p.find(new Criteria("a"), 1);   // equal, distinct instances → hit
        p.find(new Criteria("a"), 2);   // different second argument → miss

        assertEquals(2, svc.findCount);
    }

    // --- several annotations on one method ---

    @Test
    void cacheableAndCacheEvictOnOneMethod_bothApply() {
        var svc = new CombinedService();
        var p = cached(svc, new SimpleCacheManager());

        p.other(1L);
        p.loadAndResetOther(1L); // @Cacheable("main") + @CacheEvict(value = "other", allEntries = true)
        p.other(1L);             // "other" was cleared → re-invoked

        assertEquals(2, svc.otherCount);
    }

    @Test
    void afterInvocationEvict_runsOnCacheHitToo() {
        var svc = new CombinedService();
        var p = cached(svc, new SimpleCacheManager());

        p.loadAndResetOther(1L); // miss: invoked, stored in "main"
        p.other(1L);             // warms "other"
        p.loadAndResetOther(1L); // hit on "main": not invoked, but "other" is still cleared
        p.other(1L);

        assertEquals(1, svc.loadCount);
        assertEquals(2, svc.otherCount);
    }

    @Test
    void cacheableWithSeveralCacheNames_storesInEachAndHitsFromAny() {
        var cm = new SimpleCacheManager();
        var svc = new CombinedService();
        var p = cached(svc, cm);

        p.inBoth(7L);
        assertNotNull(cm.getCache("a").get(7L));
        assertNotNull(cm.getCache("b").get(7L));

        cm.getCache("a").clear();
        p.inBoth(7L);           // still a hit from "b"
        assertEquals(1, svc.bothCount);
    }

    @Test
    void cacheableHitWithCachePut_stillInvokesAndPuts() {
        var cm = new SimpleCacheManager();
        var svc = new CombinedService();
        var p = cached(svc, cm);

        p.loadAndMirror(1L);    // miss
        p.loadAndMirror(1L);    // hit on "main", but @CachePut("mirror") forces the call

        assertEquals(2, svc.mirrorCount);
        assertEquals("mirror-2", cm.getCache("mirror").get(1L).get());
    }

    // --- CacheKeyGenerator SPI ---

    @Test
    void customKeyGenerator_isUsedForBlankKeys_andReceivesTheRealTarget() {
        var cm = new SimpleCacheManager();
        var svc = new DefaultKeyService();
        List<Object> targets = new java.util.ArrayList<>();
        CacheKeyGenerator generator = (target, method, params) -> {
            targets.add(target);
            return method.getName() + "/" + params[0];
        };
        DefaultKeyService p = cached(svc, cm, generator);

        p.get(3L);

        assertNotNull(cm.getCache("items").get("get/3"));
        assertSame(svc, targets.getFirst());
    }

    @Test
    void explicitKey_winsOverKeyGenerator() {
        var cm = new SimpleCacheManager();
        CacheKeyGenerator failing = (t, m, p) -> fail("generator must not be used for an explicit key");
        CountingService p = cached(new CountingService(), cm, failing);

        p.findById(5L); // key = "#id"

        assertNotNull(cm.getCache("items").get(5L));
    }

    // --- resolution at proxy creation ---

    @Test
    void malformedKeyExpression_failsAtProxyCreation_namingTheMethod() {
        var ex = assertThrows(IllegalStateException.class, () -> cached(new BrokenKeyService(), new SimpleCacheManager()));
        assertTrue(ex.getMessage().contains("BrokenKeyService.find()"), ex.getMessage());
    }

    // --- @CachePut ---

    @Test
    void cachePutAlwaysCallsMethodAndUpdatesCache() {
        proxy.findById(1L); // miss, callCount=1
        proxy.update(1L, "updated"); // always runs, callCount=2, cache updated
        String result = proxy.findById(1L); // hit, callCount still 2
        assertEquals("updated", result);
        assertEquals(2, delegate.callCount);
    }

    // --- fixtures ---

    static class CollisionService {
        int findByIdCount = 0;
        int findByProjectCount = 0;

        @Cacheable(value = "shared", key = "#id")
        public String findById(Long id) {
            findByIdCount++;
            return "entity-" + id;
        }

        @Cacheable(value = "shared", key = "#projectId")
        public List<String> findByProject(Long projectId) {
            findByProjectCount++;
            return List.of("project-" + projectId);
        }
    }

    static class PrimitiveCollisionService {
        int findStringCount = 0;
        int findLongCount = 0;

        @Cacheable(value = "prim", key = "#id")
        public String findString(Long id) {
            findStringCount++;
            return "entity-" + id;
        }

        @Cacheable(value = "prim", key = "#id")
        public long findLong(Long id) {
            findLongCount++;
            return id;
        }
    }

    static class NoExplicitKeyService {
        int getConfigCount = 0;
        int getSettingsCount = 0;

        @Cacheable("config")
        public String getConfig() {
            getConfigCount++;
            return "cfg";
        }

        @Cacheable("config")
        public String getSettings() {
            getSettingsCount++;
            return "settings";
        }
    }

    record Criteria(String name) {
        @Override
        public String toString() {
            return "criteria"; // equal toString for every instance: the key must not rely on it
        }
    }

    static class DefaultKeyService {
        int getCount = 0;
        int findCount = 0;

        @Cacheable("items")
        public String get(Long id) {
            getCount++;
            return "item-" + id;
        }

        @CacheEvict("items")
        public void delete(Long id) {}

        @CachePut("items")
        public String refresh(Long id) {
            return "fresh-" + id;
        }

        @Cacheable("search")
        public String find(Criteria criteria, int page) {
            findCount++;
            return criteria.name() + page;
        }
    }

    static class CombinedService {
        int loadCount = 0;
        int otherCount = 0;
        int bothCount = 0;
        int mirrorCount = 0;

        @Cacheable("other")
        public String other(Long id) {
            otherCount++;
            return "other-" + id;
        }

        @Cacheable("main")
        @CacheEvict(value = "other", allEntries = true)
        public String loadAndResetOther(Long id) {
            loadCount++;
            return "main-" + id;
        }

        @Cacheable({"a", "b"})
        public String inBoth(Long id) {
            bothCount++;
            return "both-" + id;
        }

        @Cacheable("main")
        @CachePut("mirror")
        public String loadAndMirror(Long id) {
            mirrorCount++;
            return "mirror-" + mirrorCount;
        }
    }

    static class BrokenKeyService {
        @Cacheable(value = "x", key = "#(")
        public String find() {
            return "x";
        }
    }

    // --- helpers ---

    /** Proxies {@code instance} through the real {@link CacheProcessor}, as the module does. */
    static <T> T cached(T instance, CacheManager cacheManager) {
        return cached(instance, cacheManager, new SimpleKeyGenerator());
    }

    @SuppressWarnings("unchecked")
    static <T> T cached(T instance, CacheManager cacheManager, CacheKeyGenerator keyGenerator) {
        return (T) new CacheProcessor(cacheManager, keyGenerator).afterInstantiation(null, instance);
    }

    // --- service under test ---

    static class CountingService {
        int callCount = 0;

        @Cacheable(value = "items", key = "#id")
        public String findById(Long id) {
            callCount++;
            return "item-" + id;
        }

        @Cacheable("items")
        public List<String> findAll() {
            callCount++;
            return List.of("a", "b", "c");
        }

        @Cacheable(value = "items", key = "#id")
        public String findNullable(Long id) {
            callCount++;
            return null;
        }

        @CacheEvict(value = "items", allEntries = true)
        public void evictAll() {}

        @CacheEvict(value = "items", key = "#id")
        public void evictById(Long id) {}

        @CacheEvict(value = "items", allEntries = true, beforeInvocation = true)
        public void evictBeforeInvocation() {}

        @CachePut(value = "items", key = "#id")
        public String update(Long id, String value) {
            callCount++;
            return value;
        }
    }
}