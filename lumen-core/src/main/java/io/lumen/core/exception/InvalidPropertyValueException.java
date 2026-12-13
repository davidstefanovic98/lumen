package io.lumen.core.exception;

import io.lumen.core.convert.TypeCoercionException;

/**
 * A configuration property whose value can't be converted to the type it's read as - e.g.
 * {@code lumen.actuator.enabled=ture} read as a {@code boolean}. Thrown by
 * {@code Environment.getProperty(key, type)} and {@code @ConfigurationProperties} binding, so
 * the failure names the key instead of only the bad value. The underlying
 * {@link TypeCoercionException} is the cause.
 */
public class InvalidPropertyValueException extends IllegalArgumentException {

    private final String key;
    private final String value;

    public InvalidPropertyValueException(String key, String value, TypeCoercionException cause) {
        super("Invalid value for property '" + key + "': " + cause.getMessage(), cause);
        this.key = key;
        this.value = value;
    }

    public String getKey() {
        return key;
    }

    public String getValue() {
        return value;
    }

    @Override
    public synchronized TypeCoercionException getCause() {
        return (TypeCoercionException) super.getCause();
    }
}
