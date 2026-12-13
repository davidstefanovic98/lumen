package io.lumen.context;

import io.lumen.core.component.LightInstance;
import io.lumen.core.component.processor.LightProcessor;
import io.lumen.core.context.Environment;
import io.lumen.core.convert.TypeCoercion;
import io.lumen.core.convert.TypeCoercionException;
import io.lumen.core.exception.InvalidPropertyValueException;
import io.lumen.core.logging.Logger;
import io.lumen.core.logging.LoggerFactory;
import io.lumen.core.util.ReflectionUtil;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

public class ConfigurationPropertiesProcessor implements LightProcessor {

    private static final Logger logger = LoggerFactory.getLogger(ConfigurationPropertiesProcessor.class);
    private static final String ANNOTATION_NAME = "io.lumen.context.annotation.ConfigurationProperties";

    private final Environment environment;

    public ConfigurationPropertiesProcessor(Environment environment) {
        this.environment = environment;
    }

    @Override
    public Object afterInstantiation(LightInstance light, Object instance) {
        Class<?> type = ReflectionUtil.getUserClass(instance.getClass());
        String prefix = findPrefix(type);
        if (prefix == null) return instance;

        if (!prefix.isEmpty() && !prefix.endsWith(".")) {
            prefix = prefix + ".";
        }

        bindFields(instance, type, prefix);
        logger.debug("Bound @ConfigurationProperties(\"{}\") to {}", prefix, type.getSimpleName());
        return instance;
    }

    private String findPrefix(Class<?> type) {
        for (Annotation ann : type.getAnnotations()) {
            if (!ANNOTATION_NAME.equals(ann.annotationType().getName())) continue;
            try {
                String value  = (String) ann.annotationType().getMethod("value").invoke(ann);
                String prefix = (String) ann.annotationType().getMethod("prefix").invoke(ann);
                return !value.isEmpty() ? value : prefix;
            } catch (Exception ignored) {}
        }
        return null;
    }

    private void bindFields(Object instance, Class<?> type, String prefix) {
        Class<?> current = type;
        while (current != null && current != Object.class) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || Modifier.isFinal(field.getModifiers())) continue;

                String key   = prefix + toKebabCase(field.getName());
                String value = environment.getProperty(key);
                if (value != null) {
                    setField(instance, field, key, value);
                }
            }
            current = current.getSuperclass();
        }
    }

    private void setField(Object instance, Field field, String key, String raw) {
        Object value;
        try {
            // trimmed for String fields too - a trailing space in application.properties is
            // never intended (TypeCoercion trims every other target type itself)
            value = TypeCoercion.coerce(raw.trim(), field.getGenericType());
        } catch (TypeCoercionException e) {
            throw new InvalidPropertyValueException(key, raw, e);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Cannot bind property '" + key + "' to field '"
                    + field.getDeclaringClass().getSimpleName() + "." + field.getName() + "': "
                    + e.getMessage(), e);
        }
        if (value == null) return; // blank, like unset: keep the field's default
        field.setAccessible(true);
        try {
            field.set(instance, value);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Cannot set field '" + field.getName() + "'", e);
        }
    }

    private String toKebabCase(String name) {
        return name.replaceAll("([A-Z])", "-$1").toLowerCase();
    }
}
