package io.lumen.gleam.ast;

import io.lumen.core.convert.TypeCoercion;
import io.lumen.core.util.ReflectionUtil;
import io.lumen.gleam.EvaluationException;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reflective property / method access used by AST nodes.
 * Resolution order for a property named {@code foo}:
 * <ol>
 *   <li>{@code getFoo()}</li>
 *   <li>{@code isFoo()} (boolean getter)</li>
 *   <li>{@code foo()} (record component accessor or plain no-arg method)</li>
 *   <li>public field {@code foo}</li>
 * </ol>
 */
final class PropertyAccessor {

    private PropertyAccessor() {}

    static Object get(Object target, String name) {
        if (target == null) return null;
        Class<?> type = target.getClass();

        String cap = Character.toUpperCase(name.charAt(0)) + name.substring(1);

        for (String candidate : new String[]{ "get" + cap, "is" + cap, name }) {
            Method m;
            try {
                m = type.getMethod(candidate);
            } catch (NoSuchMethodException ignored) {
                continue;
            }
            return call(m, target, new Object[0],
                    "Error accessing '" + name + "' on " + type.getSimpleName());
        }

        // Public field fallback
        try {
            Field f = type.getField(name);
            f.setAccessible(true);
            return f.get(target);
        } catch (NoSuchFieldException ignored) {
        } catch (Exception e) {
            throw new EvaluationException("Error accessing field '" + name + "': " + e.getMessage(), e);
        }

        throw new EvaluationException(
                "Cannot resolve property '" + name + "' on " + type.getSimpleName());
    }

    /**
     * Invokes the public method {@code name} whose parameters accept {@code args}. A method the
     * arguments fit as-is wins; otherwise the first overload they can be converted to via
     * lumen-core's {@link TypeCoercion} (e.g. {@code 'PRO'} → an enum, {@code 5} → {@code Long},
     * {@code 'yes'} → {@code boolean}) is used, so the choice doesn't depend on the order
     * {@link Class#getMethods()} happens to return overloads in.
     */
    static Object invoke(Object target, String name, Object[] args) {
        if (target == null) throw new EvaluationException(
                "Cannot invoke '" + name + "' on null");

        List<Method> candidates = new ArrayList<>();
        for (Method m : target.getClass().getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == args.length) candidates.add(m);
        }
        String context = "Error invoking '" + name + "'";
        for (Method m : candidates) {
            if (acceptsAsIs(m.getParameterTypes(), args)) return call(m, target, args, context);
        }
        for (Method m : candidates) {
            Object[] converted = convert(args, m.getParameterTypes());
            if (converted != null) return call(m, target, converted, context);
        }
        throw new EvaluationException(
                "No method '" + name + "' on " + target.getClass().getSimpleName()
                + " accepts arguments " + Arrays.toString(args));
    }

    private static Object call(Method m, Object target, Object[] args, String context) {
        try {
            return ReflectionUtil.invokeUnwrapped(m, target, args);
        } catch (Error e) {
            throw e;
        } catch (Throwable t) {
            // the getter/method's own exception, not an InvocationTargetException wrapper
            throw new EvaluationException(context + ": " + t.getMessage(), t);
        }
    }

    private static boolean acceptsAsIs(Class<?>[] paramTypes, Object[] args) {
        for (int i = 0; i < args.length; i++) {
            if (args[i] == null ? paramTypes[i].isPrimitive()
                    : !ReflectionUtil.wrapperFor(paramTypes[i]).isInstance(args[i])) {
                return false;
            }
        }
        return true;
    }

    /** {@code args} converted to {@code paramTypes}, or {@code null} if one doesn't fit. */
    private static Object[] convert(Object[] args, Class<?>[] paramTypes) {
        Object[] result = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            try {
                result[i] = TypeCoercion.coerce(args[i], paramTypes[i]);
            } catch (IllegalArgumentException e) {
                return null;
            }
            if (result[i] == null && paramTypes[i].isPrimitive()) return null;
        }
        return result;
    }
}
