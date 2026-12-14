package io.lumen.cache;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;

class SimpleKeyGeneratorTest {

    private final SimpleKeyGenerator gen = new SimpleKeyGenerator();

    @Test
    void noArgs_isEmptyKey() throws Exception {
        assertSame(SimpleKey.EMPTY, gen.generate(null, method("noArgs")));
    }

    @Test
    void singleArg_isTheArgumentItself() throws Exception {
        assertEquals(42L, gen.generate(null, method("oneArg", Long.class), 42L));
    }

    @Test
    void keyDoesNotDependOnTheMethod_soEvictReachesWhatAnotherMethodCached() throws Exception {
        assertEquals(gen.generate(null, method("oneArg", Long.class), 1L),
                gen.generate(null, method("otherOneArg", Long.class), 1L));
    }

    @Test
    void severalArgs_areComparedByEquals() throws Exception {
        Method m = method("twoArgs", Long.class, String.class);
        assertEquals(gen.generate(null, m, 1L, "a"), gen.generate(null, m, 1L, "a"));
        assertNotEquals(gen.generate(null, m, 1L, "a"), gen.generate(null, m, 1L, "b"));
    }

    @Test
    void differentTypesWithTheSameToString_doNotCollide() throws Exception {
        Method m = method("twoArgs", Long.class, String.class);
        assertNotEquals(gen.generate(null, m, 1L, "x"), gen.generate(null, m, "1", "x"));
    }

    @Test
    void nullOrArraySingleArg_isWrapped() throws Exception {
        Method m = method("oneArg", Long.class);
        assertEquals(new SimpleKey((Object) null), gen.generate(null, m, (Object) null));

        Object arrayKey = gen.generate(null, m, (Object) new int[]{1, 2});
        assertInstanceOf(SimpleKey.class, arrayKey);
        assertEquals(arrayKey, gen.generate(null, m, (Object) new int[]{1, 2}), "arrays compared deeply");
    }

    private static Method method(String name, Class<?>... types) throws NoSuchMethodException {
        return Subject.class.getMethod(name, types);
    }

    @SuppressWarnings("unused")
    static class Subject {
        public void noArgs() {}
        public void oneArg(Long id) {}
        public void otherOneArg(Long id) {}
        public void twoArgs(Long id, String name) {}
    }
}
