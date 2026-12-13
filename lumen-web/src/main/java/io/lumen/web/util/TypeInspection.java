package io.lumen.web.util;

import io.lumen.core.convert.TypeCoercion;

public final class TypeInspection {

    private TypeInspection() {}

    /**
     * A type a single request value converts to directly (via lumen-core's {@link TypeCoercion}),
     * as opposed to a DTO bound from several parameters. Enums, {@code UUID} and {@code Duration}
     * count, so {@code @RequestParam Status status} converts instead of being object-bound.
     */
    public static boolean isSimpleType(Class<?> type) {
        return TypeCoercion.supports(type);
    }

    public static boolean isBindableType(Class<?> type) {
        return !isSimpleType(type)
                && !type.getName().startsWith("java.")
                && !type.getName().startsWith("jakarta.");
    }
}
