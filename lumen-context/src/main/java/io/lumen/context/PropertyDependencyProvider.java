package io.lumen.context;

import io.lumen.core.component.Dependency;
import io.lumen.core.component.processor.DependencyProvider;
import io.lumen.core.context.Environment;
import io.lumen.core.convert.TypeCoercion;
import io.lumen.gleam.Gleam;
import io.lumen.gleam.StandardEvaluationContext;

import static io.lumen.core.util.Utils.stripPlaceholder;

public class PropertyDependencyProvider implements DependencyProvider {

    private final Environment environment;

    public PropertyDependencyProvider(Environment environment) {
        this.environment = environment;
    }

    @Override
    public Object provide(Dependency dependency) {
        String key = dependency.getValueKey();
        if (key == null) throw new UnsupportedOperationException("Cannot provide dependency: " + dependency);

        // #{gleamExpression} — evaluate with Gleam; environment is root + variable
        if (key.startsWith("#{") && key.endsWith("}")) {
            String expr = key.substring(2, key.length() - 1);
            StandardEvaluationContext ctx = new StandardEvaluationContext(environment);
            ctx.setVariable("env", environment);
            Object result = Gleam.evaluate(expr, ctx);
            try {
                return TypeCoercion.coerce(result, dependency.getType());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("@Value(\"" + key + "\") evaluated to '" + result
                        + "', which can't be injected as " + dependency.getType().getSimpleName()
                        + ": " + e.getMessage(), e);
            }
        }

        // ${property.key} — property lookup (existing behaviour)
        return environment.getProperty(stripPlaceholder(key), dependency.getType());
    }

    @Override
    public boolean canProvide(Dependency dependency) {
        return dependency.getValueKey() != null;
    }
}
