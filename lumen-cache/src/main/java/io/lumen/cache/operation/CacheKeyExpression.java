package io.lumen.cache.operation;

import io.lumen.cache.CacheKeyGenerator;
import io.lumen.gleam.Expression;
import io.lumen.gleam.Gleam;
import io.lumen.gleam.StandardEvaluationContext;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;

/**
 * The {@code key} attribute of a cache annotation, parsed once when the method's operations
 * are resolved:
 * <ul>
 *   <li>blank → the {@link CacheKeyGenerator}'s key for the call;</li>
 *   <li>starting with {@code #} → a Gleam expression, with every parameter bound as
 *       {@code #paramName} (needs {@code -parameters}) and the target light as root object,
 *       e.g. {@code #product.id};</li>
 *   <li>anything else → that literal string.</li>
 * </ul>
 */
public sealed interface CacheKeyExpression {

    Object resolve(CacheKeyGenerator generator, Object target, Method method, Object[] args);

    static CacheKeyExpression parse(String key) {
        if (key == null || key.isBlank()) return Generated.INSTANCE;
        if (key.startsWith("#")) return new Evaluated(Gleam.parse(key));
        return new Literal(key);
    }

    enum Generated implements CacheKeyExpression {
        INSTANCE;

        @Override
        public Object resolve(CacheKeyGenerator generator, Object target, Method method, Object[] args) {
            return generator.generate(target, method, args);
        }
    }

    record Literal(String key) implements CacheKeyExpression {
        @Override
        public Object resolve(CacheKeyGenerator generator, Object target, Method method, Object[] args) {
            return key;
        }
    }

    record Evaluated(Expression expression) implements CacheKeyExpression {
        @Override
        public Object resolve(CacheKeyGenerator generator, Object target, Method method, Object[] args) {
            StandardEvaluationContext ctx = new StandardEvaluationContext(target);
            Parameter[] params = method.getParameters();
            for (int i = 0; i < params.length && i < args.length; i++) {
                ctx.setVariable(params[i].getName(), args[i]);
            }
            return expression.evaluate(ctx);
        }
    }
}
