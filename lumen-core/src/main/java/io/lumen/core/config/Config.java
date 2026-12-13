package io.lumen.core.config;

import io.lumen.core.context.Environment;
import io.lumen.core.convert.TypeCoercion;

import java.util.HashMap;
import java.util.Map;

public class Config {
    private final Map<String, String> properties = new HashMap<>();
    private Environment environment;

    public Config(Environment env) {
        this.environment = env;
    }

    public Config() {
        this.environment = new Environment();
    }

    public void set(String key, String value) {
        properties.put(key, value);
    }

    public String get(String key) {
        return properties.get(key);
    }

    public <T> T get(String key, Class<T> type) {
        return TypeCoercion.coerce(properties.get(key), type);
    }

    // --- environment-aware ---
    public boolean isProfileActive(String profile) {
        return environment != null && environment.isProfileActive(profile);
    }
}

