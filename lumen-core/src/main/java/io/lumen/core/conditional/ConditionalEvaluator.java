package io.lumen.core.conditional;

import io.lumen.core.component.LightMetadata;
import io.lumen.core.util.ReflectionUtil;

public class ConditionalEvaluator {

    public boolean shouldInstantiate(LightMetadata metadata, ConditionalContext ctx) {
        if (metadata.getConditions() != null) {
            for (Condition c : metadata.getConditions()) {
                if (!c.matches(ctx))
                    return false;
            }
        }

        Class<? extends Condition>[] condClasses = metadata.getConditionalClasses();
        if (condClasses == null)
            return true;

        for (Class<? extends Condition> clazz : condClasses) {
            if (!instantiate(clazz).matches(ctx)) {
                return false;
            }
        }

        return true;
    }

    private static Condition instantiate(Class<? extends Condition> clazz) {
        try {
            return ReflectionUtil.newInstanceUnwrapped(clazz.getDeclaredConstructor());
        } catch (Error e) {
            throw e;
        } catch (Throwable t) {
            throw new RuntimeException("Failed to instantiate condition: " + clazz, t);
        }
    }
}
