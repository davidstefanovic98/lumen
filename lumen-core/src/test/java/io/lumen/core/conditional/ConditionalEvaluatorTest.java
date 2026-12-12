package io.lumen.core.conditional;

import io.lumen.core.component.LightMetadata;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ConditionalEvaluatorTest {

    public static class Always implements Condition {
        @Override public boolean matches(ConditionalContext context) { return true; }
    }

    public static class FailingConstructor implements Condition {
        public FailingConstructor() { throw new IllegalStateException("condition-ctor-boom"); }
        @Override public boolean matches(ConditionalContext context) { return true; }
    }

    public static class FailingMatch implements Condition {
        @Override public boolean matches(ConditionalContext context) {
            throw new IllegalStateException("condition-match-boom");
        }
    }

    @SafeVarargs
    private static LightMetadata metadataWith(Class<? extends Condition>... conditions) {
        LightMetadata metadata = new LightMetadata(null, null, null);
        metadata.setConditionalClasses(conditions);
        return metadata;
    }

    @Test
    void matchingCondition_allowsInstantiation() {
        assertTrue(new ConditionalEvaluator().shouldInstantiate(metadataWith(Always.class), null));
    }

    @Test
    void conditionConstructorThrows_causeIsTheConstructorsOwnException() {
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> new ConditionalEvaluator().shouldInstantiate(metadataWith(FailingConstructor.class), null));

        assertInstanceOf(IllegalStateException.class, ex.getCause(),
                "the cause must be what the constructor threw, not InvocationTargetException");
        assertEquals("condition-ctor-boom", ex.getCause().getMessage());
    }

    @Test
    void conditionMatchThrows_propagatesAsItself_notMislabelledAsAnInstantiationFailure() {
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> new ConditionalEvaluator().shouldInstantiate(metadataWith(FailingMatch.class), null));

        assertEquals("condition-match-boom", ex.getMessage());
    }
}
