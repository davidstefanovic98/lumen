package io.lumen.core.context;

import io.lumen.core.convert.TypeCoercion;
import io.lumen.core.convert.TypeCoercionException;
import io.lumen.core.exception.InvalidPropertyValueException;

import java.util.*;

public class Environment {
    private final Map<String, String> properties = new HashMap<>();
    private final Set<String> activeProfiles = new LinkedHashSet<>();

    public void setProperty(String key, String value) {
        properties.put(key, value);
    }

    public Map<String, String> getProperties() {
        return Collections.unmodifiableMap(properties);
    }

    public String getProperty(String key) {
        return properties.get(key);
    }

    public String getProperty(String key, String defaultValue) {
        String value = properties.get(key);
        return value != null ? value : defaultValue;
    }

    /**
     * The property converted to {@code type} via {@link TypeCoercion} - any of its supported
     * types, including enums and {@code Duration}. Booleans are strict, so a typo fails instead of
     * reading as {@code false}.
     *
     * @return the converted value, or {@code null} if the property is unset or blank
     * @throws InvalidPropertyValueException if the value doesn't convert (names the key)
     * @throws IllegalArgumentException if {@code type} isn't supported
     */
    public <T> T getProperty(String key, Class<T> type) {
        String value = properties.get(key);
        try {
            return TypeCoercion.coerce(value, type);
        } catch (TypeCoercionException e) {
            throw new InvalidPropertyValueException(key, value, e);
        }
    }

    /**
     * Like {@link #getProperty(String, Class)}, but {@code defaultValue} when the property is
     * unset or blank. Use this instead of hand-parsing {@code getProperty(key, "default")}, which
     * bypasses the strict boolean and error-reporting rules.
     */
    public <T> T getProperty(String key, Class<T> type, T defaultValue) {
        T value = getProperty(key, type);
        return value != null ? value : defaultValue;
    }

    public void setActiveProfile(String profile) {
        activeProfiles.clear();
        activeProfiles.add(profile);
    }

    public void setActiveProfiles(String... profiles) {
        activeProfiles.clear();
        Collections.addAll(activeProfiles, profiles);
    }

    public Set<String> getActiveProfiles() {
        return Collections.unmodifiableSet(activeProfiles);
    }

    public boolean isProfileActive(String profile) {
        return activeProfiles.contains(profile);
    }
}
