package io.lumen.core.convert;

/**
 * A value that can't be converted to a type {@link TypeCoercion} otherwise supports - e.g.
 * {@code "abc"} to {@code int}, {@code "ture"} to {@code boolean}, or an unknown enum constant.
 *
 * <p>An unsupported <em>target type</em> is deliberately not this exception but a plain
 * {@link IllegalArgumentException}: that's a programming error in the declaration (a field or
 * parameter type nothing can convert to), not bad input, and callers translate the two
 * differently - lumen-web maps this one to a 400 and the other to a 500.
 *
 * <p>Extends {@link IllegalArgumentException} so code that caught the
 * {@link NumberFormatException}s the old hand-rolled coercions leaked keeps working.
 *
 * <p>The message names the value and the target type and is safe to show to a client.
 */
public class TypeCoercionException extends IllegalArgumentException {

    private final transient Object value;
    private final Class<?> targetType;

    public TypeCoercionException(Object value, Class<?> targetType, String hint, Throwable cause) {
        super("Cannot convert '" + value + "' to " + targetType.getSimpleName()
                + (hint != null ? " (" + hint + ")" : ""), cause);
        this.value = value;
        this.targetType = targetType;
    }
    
    public Object getValue() {
        return value;
    }

    public Class<?> getTargetType() {
        return targetType;
    }
}
