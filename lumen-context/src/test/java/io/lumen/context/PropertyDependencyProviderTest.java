package io.lumen.context;

import io.lumen.core.component.Dependency;
import io.lumen.core.context.Environment;
import io.lumen.core.exception.InvalidPropertyValueException;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class PropertyDependencyProviderTest {

    enum Level { LOW, HIGH }

    private final Environment env = new Environment();
    private final PropertyDependencyProvider provider = new PropertyDependencyProvider(env);

    private static Dependency value(Class<?> type, String key) {
        return new Dependency(type, null, true, false, null, Dependency.DependencyType.VALUE, key, false);
    }

    @Test
    void placeholder_coercesThroughTheSharedTypeSet() {
        env.setProperty("app.timeout", "250ms");
        assertEquals(Duration.ofMillis(250), provider.provide(value(Duration.class, "${app.timeout}")));
    }

    @Test
    void placeholder_badValue_namesTheProperty() {
        env.setProperty("app.level", "MEDIUM");
        var ex = assertThrows(InvalidPropertyValueException.class,
                () -> provider.provide(value(Level.class, "${app.level}")));
        assertEquals("app.level", ex.getKey());
    }

    @Test
    void expressionResult_isCoercedToTheDeclaredType() {
        // Used to fall through `return (T) value` for any type outside int/long/boolean/double,
        // handing the String "HIGH" to an enum-typed injection point
        assertEquals(Level.HIGH, provider.provide(value(Level.class, "#{'high'}")));
    }

    @Test
    void expressionResult_widenedNumber() {
        assertEquals(7L, provider.provide(value(long.class, "#{7}")));
    }

    @Test
    void expressionResult_notConvertible_failsNamingTheExpression() {
        var ex = assertThrows(IllegalArgumentException.class,
                () -> provider.provide(value(Integer.class, "#{'seven'}")));
        assertTrue(ex.getMessage().contains("#{'seven'}"), ex.getMessage());
    }
}
