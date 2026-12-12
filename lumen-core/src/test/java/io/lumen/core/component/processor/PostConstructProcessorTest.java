package io.lumen.core.component.processor;

import io.lumen.core.annotation.PostConstruct;
import io.lumen.core.exception.LightInstantiationException;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;

import static org.junit.jupiter.api.Assertions.*;

class PostConstructProcessorTest {

    static class Initialized {
        boolean initialized;

        @PostConstruct
        void init() { initialized = true; }
    }

    static class FailingInit {
        @PostConstruct
        void init() { throw new IllegalStateException("init-boom"); }
    }

    @Test
    void invokesPostConstructMethod() {
        Initialized instance = new Initialized();

        new PostConstructProcessor().afterInstantiation(null, instance);

        assertTrue(instance.initialized);
    }

    @Test
    void failingPostConstruct_reportsTheUserExceptionAndMethod_notTheReflectionWrapper() {
        LightInstantiationException ex = assertThrows(LightInstantiationException.class,
                () -> new PostConstructProcessor().afterInstantiation(null, new FailingInit()));

        assertInstanceOf(IllegalStateException.class, ex.getCause(),
                "the cause must be the exception @PostConstruct threw, not InvocationTargetException");
        assertEquals("init-boom", ex.getCause().getMessage());
        assertFalse(ex.getMessage().contains(InvocationTargetException.class.getSimpleName()));
        assertTrue(ex.getMessage().contains("FailingInit.init()"),
                "the message should name the failing method: " + ex.getMessage());
    }
}
