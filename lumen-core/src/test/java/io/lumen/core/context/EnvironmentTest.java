package io.lumen.core.context;

import io.lumen.core.convert.TypeCoercionException;
import io.lumen.core.exception.InvalidPropertyValueException;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class EnvironmentTest {

    enum Mode { FAST, SAFE }

    private final Environment env = new Environment();

    @Test
    void typedLookup_coversTheSharedTypeSet() {
        env.setProperty("timeout", "30s");
        env.setProperty("mode", "safe");
        env.setProperty("ratio", "0.75");

        assertEquals(Duration.ofSeconds(30), env.getProperty("timeout", Duration.class));
        assertEquals(Mode.SAFE, env.getProperty("mode", Mode.class));
        assertEquals(0.75, env.getProperty("ratio", Double.class)); // used to be "Unsupported type"
    }

    @Test
    void misspelledBoolean_failsInsteadOfSilentlyBecomingFalse() {
        env.setProperty("lumen.feature.enabled", "ture");

        var ex = assertThrows(InvalidPropertyValueException.class,
                () -> env.getProperty("lumen.feature.enabled", Boolean.class));

        assertEquals("lumen.feature.enabled", ex.getKey());
        assertEquals("ture", ex.getValue());
        assertInstanceOf(TypeCoercionException.class, ex.getCause());
        assertTrue(ex.getMessage().contains("lumen.feature.enabled"), ex.getMessage());
    }

    @Test
    void malformedNumber_namesTheProperty() {
        env.setProperty("server.port", "80a");

        var ex = assertThrows(InvalidPropertyValueException.class,
                () -> env.getProperty("server.port", Integer.class));

        assertEquals("server.port", ex.getKey());
    }

    @Test
    void typedLookupWithDefault() {
        assertEquals(true, env.getProperty("missing", Boolean.class, true));
        assertEquals(4, env.getProperty("missing", int.class, 4));

        env.setProperty("blank", " ");
        assertEquals(4, env.getProperty("blank", Integer.class, 4));

        env.setProperty("present", "off");
        assertEquals(false, env.getProperty("present", Boolean.class, true));
    }

    @Test
    void missingWithoutDefault_isNull() {
        assertNull(env.getProperty("missing", Integer.class));
    }
}
