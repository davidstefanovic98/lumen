package io.lumen.web.util;

import io.lumen.core.convert.TypeCoercion;
import io.lumen.core.convert.TypeCoercionException;
import io.lumen.web.exception.TypeConversionException;

import java.lang.reflect.Type;

/**
 * lumen-web's adapter over lumen-core's {@link TypeCoercion} for values taken from a request
 * (path variables, request parameters, headers, bound DTO fields). The conversion itself is
 * shared with the rest of the framework; this class only decides what a failure means here:
 * a value the client sent that doesn't convert is {@link TypeConversionException} (400), while an
 * unsupported parameter type stays an {@link IllegalArgumentException} (a 500 - the handler's
 * declaration is wrong, not the request).
 */
public final class TypeConverter {

    private TypeConverter() {}

    public static Object convert(String value, Class<?> targetType) {
        return convert(value, (Type) targetType);
    }

    /**
     * Also handles comma-separated {@code List<T>}/{@code Set<T>}/arrays, for DTO fields and
     * constructor parameters bound by {@link ObjectBinder} (e.g. {@code ?tags=a,b}).
     */
    public static Object convert(String value, Type targetType) {
        try {
            return TypeCoercion.coerce(value, targetType);
        } catch (TypeCoercionException e) {
            throw new TypeConversionException(e.getMessage(), e);
        }
    }
}
