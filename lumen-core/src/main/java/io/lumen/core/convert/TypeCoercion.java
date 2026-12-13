package io.lumen.core.convert;

import io.lumen.core.util.ReflectionUtil;

import java.lang.reflect.Array;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The one String → type conversion every part of Lumen uses: {@code Environment} property
 * lookups, {@code @ConfigurationProperties} binding, {@code @Value} injection, lumen-web's
 * {@code @RequestParam}/{@code @PathVariable}/{@code @RequestHeader} arguments, and lumen-gleam's
 * method-argument adaptation. These used to be six independent copies, each supporting a
 * different subset of types and failing differently on bad input.
 *
 * <p>Supported scalar targets (Spring's default set): {@code String}, all eight primitives and
 * their wrappers, enums, {@code BigDecimal}, {@code BigInteger}, {@code UUID} and
 * {@code Duration}. {@link #coerce(Object, Type)} additionally handles comma-separated
 * {@code List}/{@code Set}/{@code Collection} (element type from the generic signature,
 * {@code String} if raw) and arrays.
 *
 * <p>Rules:
 * <ul>
 *   <li>A value that already is an instance of the target type is returned as-is.</li>
 *   <li>Sources are text ({@code CharSequence}), {@code Number}, {@code Boolean},
 *       {@code Character} or an enum constant (by its name); anything else is unsupported.</li>
 *   <li>Text is trimmed for every target except {@code String}. Blank text is {@code null} for a
 *       non-primitive target and an error for a primitive one.</li>
 *   <li>Booleans are strict: {@code true/false/yes/no/on/off/1/0} in any case; anything else is
 *       an error rather than silently {@code false}.</li>
 *   <li>Enums match the exact constant name first, then case-insensitively.</li>
 *   <li>Durations accept ISO-8601 ({@code PT30S}) or a number with an optional unit
 *       ({@code ns, us, ms, s, m, h, d}); no unit means milliseconds.</li>
 * </ul>
 *
 * <p>A value that doesn't convert throws {@link TypeCoercionException}; an unsupported target
 * type throws a plain {@link IllegalArgumentException} (see that exception for why they differ).
 *
 * <p>The supported set is fixed for now; a user-extensible converter SPI is tracked in
 * ROADMAP.md.
 */
public final class TypeCoercion {

    private static final Map<Class<?>, Function<String, ?>> PARSERS = Map.ofEntries(
            Map.entry(String.class, s -> s),
            Map.entry(Boolean.class, TypeCoercion::parseBoolean),
            Map.entry(Byte.class, Byte::valueOf),
            Map.entry(Short.class, Short::valueOf),
            Map.entry(Integer.class, Integer::valueOf),
            Map.entry(Long.class, Long::valueOf),
            Map.entry(Float.class, Float::valueOf),
            Map.entry(Double.class, Double::valueOf),
            Map.entry(Character.class, TypeCoercion::parseCharacter),
            Map.entry(BigDecimal.class, BigDecimal::new),
            Map.entry(BigInteger.class, BigInteger::new),
            Map.entry(java.util.UUID.class, java.util.UUID::fromString),
            Map.entry(Duration.class, TypeCoercion::parseDuration));

    private static final String BOOLEAN_HINT = "expected one of true, false, yes, no, on, off, 1, 0";
    private static final String CHARACTER_HINT = "expected a single character";
    private static final String DURATION_HINT = "expected e.g. 500ms, 30s, 5m or ISO-8601 like PT30S";

    private static final Pattern SIMPLE_DURATION = Pattern.compile("([+-]?\\d+)([a-zA-Z]{0,2})");

    private TypeCoercion() {}

    /** Whether {@code type} is a scalar target this class can convert to. */
    public static boolean supports(Class<?> type) {
        Class<?> boxed = box(type);
        return boxed.isEnum() || PARSERS.containsKey(boxed);
    }

    /**
     * Converts {@code value} to {@code type}: a supported scalar, or an array/collection class,
     * which is handled as {@link #coerce(Object, Type)} describes.
     *
     * @return the converted value, boxed for a primitive target; {@code null} for a {@code null}
     *         value, or for blank text and a non-primitive target
     * @throws TypeCoercionException if the value can't be converted
     * @throws IllegalArgumentException if {@code type} isn't supported
     */
    @SuppressWarnings("unchecked")
    public static <T> T coerce(Object value, Class<T> type) {
        if (isMultiValued(type)) return (T) coerce(value, (Type) type);
        if (value == null) return null;
        Class<?> boxed = box(type);
        if (boxed.isInstance(value)) return (T) value;
        if (!supports(type)) {
            throw new IllegalArgumentException(
                    "No conversion from " + value.getClass().getName() + " to " + type.getName());
        }

        String text = asText(value, type);
        if (boxed != String.class) {
            text = text.trim();
            if (text.isEmpty()) {
                if (type.isPrimitive()) {
                    throw new TypeCoercionException(value, type, "a value is required", null);
                }
                return null;
            }
        }

        if (boxed.isEnum()) {
            return (T) parseEnum(text, (Class<? extends Enum<?>>) boxed, type);
        }
        try {
            return (T) PARSERS.get(boxed).apply(text);
        } catch (TypeCoercionException e) {
            throw e;
        } catch (HintedFailure e) {
            throw new TypeCoercionException(text, type, e.getMessage(), e.getCause());
        } catch (RuntimeException e) {
            // NumberFormatException, UUID's IllegalArgumentException, ...
            throw new TypeCoercionException(text, type, null, e);
        }
    }

    /**
     * Converts {@code value} to {@code type}, which may also be a {@code List}, {@code Set},
     * {@code Collection} (raw or parameterized with a supported element type) or an array of a
     * supported type. A text value for those is split on commas; each element is trimmed, blank
     * elements are dropped, and the rest are converted with {@link #coerce(Object, Class)}.
     *
     * @throws TypeCoercionException if the value or one of its elements can't be converted
     * @throws IllegalArgumentException if {@code type} isn't supported
     */
    public static Object coerce(Object value, Type type) {
        if (type instanceof Class<?> cls && !isMultiValued(cls)) {
            return coerce(value, cls);
        }

        Class<?> raw = rawClass(type);
        if (value == null) return null;
        if (raw.isInstance(value)) return value;
        if (!(value instanceof CharSequence text)) {
            throw new IllegalArgumentException(
                    "No conversion from " + value.getClass().getName() + " to " + type.getTypeName());
        }

        Class<?> elementType = elementType(type, raw);
        List<Object> elements = new ArrayList<>();
        for (String part : text.toString().split(",")) {
            String element = part.trim();
            if (element.isEmpty()) continue;
            elements.add(coerce(element, elementType));
        }

        if (raw.isArray()) {
            Object array = Array.newInstance(elementType, elements.size());
            for (int i = 0; i < elements.size(); i++) {
                Array.set(array, i, elements.get(i));
            }
            return array;
        }
        if (raw == Set.class) return new LinkedHashSet<>(elements);
        if (raw == List.class || raw == Collection.class) return elements;
        throw new IllegalArgumentException("Unsupported collection type " + type.getTypeName()
                + "; declare it as List, Set or Collection");
    }

    // ── internals ─────────────────────────────────────────────────────────────

    private static boolean isMultiValued(Class<?> type) {
        return type.isArray() || Collection.class.isAssignableFrom(type);
    }

    private static Class<?> box(Class<?> type) {
        return ReflectionUtil.wrapperFor(type);
    }

    private static String asText(Object value, Class<?> type) {
        if (value instanceof CharSequence || value instanceof Number
                || value instanceof Boolean || value instanceof Character) {
            return value.toString();
        }
        if (value instanceof Enum<?> e) return e.name();
        throw new IllegalArgumentException(
                "No conversion from " + value.getClass().getName() + " to " + type.getName());
    }

    private static Class<?> rawClass(Type type) {
        if (type instanceof Class<?> cls) return cls;
        if (type instanceof ParameterizedType p && p.getRawType() instanceof Class<?> cls) return cls;
        throw new IllegalArgumentException("Unsupported target type " + type.getTypeName());
    }

    private static Class<?> elementType(Type type, Class<?> raw) {
        Class<?> element;
        if (raw.isArray()) {
            element = raw.getComponentType();
        } else if (type instanceof ParameterizedType p) {
            Type arg = p.getActualTypeArguments()[0];
            if (!(arg instanceof Class<?> cls)) {
                throw new IllegalArgumentException("Unsupported element type in " + type.getTypeName());
            }
            element = cls;
        } else {
            element = String.class;
        }
        if (!supports(element)) {
            throw new IllegalArgumentException("Unsupported element type in " + type.getTypeName());
        }
        return element;
    }

    private static Boolean parseBoolean(String text) {
        return switch (text.toLowerCase(Locale.ROOT)) {
            case "true", "yes", "on", "1" -> Boolean.TRUE;
            case "false", "no", "off", "0" -> Boolean.FALSE;
            default -> throw new HintedFailure(BOOLEAN_HINT, null);
        };
    }

    private static Character parseCharacter(String text) {
        if (text.length() != 1) throw new HintedFailure(CHARACTER_HINT, null);
        return text.charAt(0);
    }

    private static Object parseEnum(String text, Class<? extends Enum<?>> enumType, Class<?> declared) {
        Enum<?>[] constants = enumType.getEnumConstants();
        for (Enum<?> constant : constants) {
            if (constant.name().equals(text)) return constant;
        }
        for (Enum<?> constant : constants) {
            if (constant.name().equalsIgnoreCase(text)) return constant;
        }
        throw new TypeCoercionException(text, declared,
                "expected one of " + Arrays.stream(constants).map(Enum::name).toList(), null);
    }

    private static Duration parseDuration(String text) {
        try {
            if (text.charAt(0) == 'P' || text.charAt(0) == 'p'
                    || (text.length() > 1 && (text.charAt(1) == 'P' || text.charAt(1) == 'p'))) {
                return Duration.parse(text);
            }
        } catch (DateTimeParseException e) {
            throw new HintedFailure(DURATION_HINT, e);
        }
        Matcher m = SIMPLE_DURATION.matcher(text);
        if (!m.matches()) throw new HintedFailure(DURATION_HINT, null);
        long amount;
        try {
            amount = Long.parseLong(m.group(1));
        } catch (NumberFormatException e) {
            throw new HintedFailure(DURATION_HINT, e);
        }
        ChronoUnit unit = switch (m.group(2).toLowerCase(Locale.ROOT)) {
            case "ns" -> ChronoUnit.NANOS;
            case "us" -> ChronoUnit.MICROS;
            case "", "ms" -> ChronoUnit.MILLIS;
            case "s" -> ChronoUnit.SECONDS;
            case "m" -> ChronoUnit.MINUTES;
            case "h" -> ChronoUnit.HOURS;
            case "d" -> ChronoUnit.DAYS;
            default -> throw new HintedFailure(DURATION_HINT, null);
        };
        return Duration.of(amount, unit);
    }

    /** A parser failure carrying a human-readable hint; turned into a TypeCoercionException. */
    private static final class HintedFailure extends RuntimeException {
        HintedFailure(String hint, Throwable cause) {
            super(hint, cause, false, false);
        }
    }
}
