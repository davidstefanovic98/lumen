package io.lumen.core.util;

import io.lumen.core.exception.LightInitializationException;

import java.lang.annotation.Annotation;
import java.lang.reflect.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ReflectionUtil {

    /**
     * Find the most suitable constructor for the given class.
     * If multiple constructors exist, the one with the most parameters is chosen.
     */
    public static Constructor<?> findConstructor(Class<?> type) {
        Constructor<?>[] constructors = type.getDeclaredConstructors();

        if (constructors.length == 0) {
            throw new LightInitializationException("No constructor found for " + type.getName());
        }

        Constructor<?> selected;

        if (constructors.length == 1) {
            selected = constructors[0];
        } else {
            // Multiple constructors - pick the one with the most parameters
            selected = null;
            int maxParams = -1;
            for (Constructor<?> ctor : constructors) {
                if (ctor.getParameterCount() > maxParams) {
                    maxParams = ctor.getParameterCount();
                    selected = ctor;
                }
            }
        }

        if (selected == null) {
            // This should never happen, but we guard against NPE
            throw new LightInitializationException(
                    "Failed to select a constructor for " + type.getName()
            );
        }

        selected.setAccessible(true);
        return selected;
    }

    /**
     * Extract generic type from a collection parameter.
     */
    public static Class<?> getGenericType(Parameter parameter) {
        java.lang.reflect.Type genericType = parameter.getParameterizedType();

        if (genericType instanceof ParameterizedType paramType) {
            Type[] typeArgs = paramType.getActualTypeArguments();

            if (typeArgs.length > 0 && typeArgs[0] instanceof Class) {
                return (Class<?>) typeArgs[0];
            }
        }

        // Fallback to Object if we can't determine the type
        return Object.class;
    }

    /**
     * Returns the real, user-declared class behind a ByteBuddy-generated proxy, or {@code type}
     * itself if it isn't a proxy. All Lumen proxies are created via {@code .subclass(type)}, so
     * a proxy class's name always contains {@code "$ByteBuddy$"} and its immediate superclass is
     * the original class - this walks up past any such generated subclasses. Use this whenever
     * a class name is shown to a developer (log messages, exception messages); showing the raw
     * proxy class name (e.g. {@code TaskController$ByteBuddy$EV0DpoOT}) is confusing since it's
     * not something anyone wrote.
     */
    public static Class<?> getUserClass(Class<?> type) {
        Class<?> current = type;
        while (current != null && current.getName().contains("$ByteBuddy$")) {
            current = current.getSuperclass();
        }
        return current;
    }

    /**
     * Finds an annotation on a method by walking up the class hierarchy.
     * ByteBuddy-generated proxy override methods carry no annotations, so a plain
     * {@code method.getAnnotation()} call will miss annotations declared on the
     * original class. This method resolves through superclasses until it finds the
     * annotation at method level, then falls back to class level at each step.
     */
    public static <A extends Annotation> A findAnnotation(Method method, Class<A> annotationType) {
        Class<?> current = method.getDeclaringClass();
        while (current != null && current != Object.class) {
            try {
                Method declared = current.getDeclaredMethod(method.getName(), method.getParameterTypes());
                A ann = declared.getAnnotation(annotationType);
                if (ann != null) return ann;
            } catch (NoSuchMethodException ignored) {}
            A classAnn = current.getAnnotation(annotationType);
            if (classAnn != null) return classAnn;
            current = current.getSuperclass();
        }
        return null;
    }

    public static boolean hasAnnotation(Method method, Class<? extends Annotation> annotation) {
        return hasAnnotation(method, annotation, new HashSet<>());
    }

    public static boolean hasAnnotation(Class<?> target, Class<? extends Annotation> annotation) {
        return hasAnnotation(target, annotation, new HashSet<>());
    }

    private static boolean hasAnnotation(
            AnnotatedElement element,
            Class<? extends Annotation> target,
            Set<AnnotatedElement> visited
    ) {
        if (visited.contains(element))
            return false;

        visited.add(element);

        if (element.isAnnotationPresent(target)) return true;

        for (Annotation ann : element.getAnnotations()) {
            if (hasAnnotation(ann.annotationType(), target, visited)) {
                return true;
            }
        }
        return false;
    }

    // ── Primitive / wrapper helpers ───────────────────────────────────────────

    private static final Map<Class<?>, Class<?>> PRIMITIVE_TO_WRAPPER = Map.of(
            boolean.class, Boolean.class,
            byte.class,    Byte.class,
            char.class,    Character.class,
            short.class,   Short.class,
            int.class,     Integer.class,
            long.class,    Long.class,
            float.class,   Float.class,
            double.class,  Double.class
    );

    /**
     * Returns the wrapper type for a primitive, or the type itself if it is not primitive.
     * e.g. {@code long.class → Long.class}, {@code String.class → String.class}.
     */
    public static Class<?> wrapperFor(Class<?> type) {
        return PRIMITIVE_TO_WRAPPER.getOrDefault(type, type);
    }
    
    /**
     * Returns {@code true} if the given class or any superclass carries any of the supplied
     * annotations at class level or on any declared method.
     * Use this in processors to decide whether a light needs proxying.
     */
    @SafeVarargs
    public static boolean hasAnnotationInHierarchy(Class<?> type, Class<? extends Annotation>... annotationTypes) {
        Class<?> current = type;
        while (current != null && current != Object.class) {
            for (Class<? extends Annotation> ann : annotationTypes) {
                if (current.isAnnotationPresent(ann)) 
                    return true;
            }
            for (Method method : current.getDeclaredMethods()) {
                for (Class<? extends Annotation> ann : annotationTypes) {
                    if (method.isAnnotationPresent(ann)) 
                        return true;
                }
            }
            current = current.getSuperclass();
        }
        return false;
    }

    /**
     * Returns every method declared on {@code type} or any of its superclasses (excluding
     * {@code Object}), so annotated handler/advice methods inherited from a base class are
     * found the same way as ones declared directly. When a subclass overrides a method, only
     * the subclass's version is included - the hierarchy is walked from {@code type} upward and
     * the first (i.e. most-derived) declaration of each name+parameter-types signature wins.
     */
    public static List<Method> getAllMethods(Class<?> type) {
        Map<String, Method> methodsBySignature = new LinkedHashMap<>();
        Class<?> current = type;
        while (current != null && current != Object.class) {
            for (Method method : current.getDeclaredMethods()) {
                String signature = method.getName() + Arrays.toString(method.getParameterTypes());
                methodsBySignature.putIfAbsent(signature, method);
            }
            current = current.getSuperclass();
        }
        return new ArrayList<>(methodsBySignature.values());
    }

    /**
     * Returns every field declared on {@code type} or any of its superclasses (excluding
     * {@code Object}), so fields inherited from a base class (e.g. a shared DTO superclass) are
     * bound the same way as fields declared directly. If a subclass shadows a superclass field
     * with the same name, the hierarchy is walked from {@code type} upward and the subclass's
     * field wins.
     */
    public static List<Field> getAllFields(Class<?> type) {
        Map<String, Field> fieldsByName = new LinkedHashMap<>();
        Class<?> current = type;
        while (current != null && current != Object.class) {
            for (Field field : current.getDeclaredFields()) {
                fieldsByName.putIfAbsent(field.getName(), field);
            }
            current = current.getSuperclass();
        }
        return new ArrayList<>(fieldsByName.values());
    }

    // ── Classloader-resilient annotation helpers ──────────────────────────────
    // exec:java and similar runners can load the same annotation class via two
    // different ClassLoaders, making isAnnotationPresent() return false even
    // when the annotation IS present. These methods compare by class name instead.

    public static boolean hasAnnotationByName(AnnotatedElement element, String annotationClassName) {
        for (Annotation ann : element.getAnnotations()) {
            if (annotationClassName.equals(ann.annotationType().getName())) return true;
        }
        return false;
    }

    public static String getAnnotationStringValue(AnnotatedElement element, String annotationClassName) {
        for (Annotation ann : element.getAnnotations()) {
            if (annotationClassName.equals(ann.annotationType().getName())) {
                try {
                    return (String) ann.annotationType().getMethod("value").invoke(ann);
                } catch (Exception ignored) {}
            }
        }
        return null;
    }

    /**
     * Invokes {@code method} reflectively and, if the method itself throws, rethrows that exception
     * as-is instead of the {@link InvocationTargetException} wrapper {@link Method#invoke} puts
     * around it. This is the single implementation every framework call into user code goes
     * through (proxy chains, controller and {@code @ExceptionHandler} methods, lifecycle callbacks,
     * {@code @Light} factories, {@code @Scheduled}/{@code @EventListener} methods), so a user's
     * {@code catch (TheirException e)} and the framework's own exception mapping see the real type,
     * and log/error messages carry the real message rather than the wrapper's {@code null} one.
     * <p>
     * Failures of the reflective call itself ({@link IllegalAccessException},
     * {@link IllegalArgumentException}) are framework defects, not user exceptions, and propagate
     * unchanged. Non-public methods, or methods of non-public classes, are made accessible first.
     */
    public static Object invokeUnwrapped(Method method, Object target, Object... args) throws Throwable {
        if (!Modifier.isPublic(method.getModifiers())
                || !Modifier.isPublic(method.getDeclaringClass().getModifiers())) {
            method.setAccessible(true);
        }
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getTargetException();
        }
    }

    /**
     * The constructor counterpart of {@link #invokeUnwrapped}: if the constructor itself throws,
     * that exception is rethrown as-is instead of {@link Constructor#newInstance}'s
     * {@link InvocationTargetException} wrapper. Non-public constructors, or constructors of
     * non-public classes, are made accessible first.
     */
    public static <T> T newInstanceUnwrapped(Constructor<T> constructor, Object... args) throws Throwable {
        if (!Modifier.isPublic(constructor.getModifiers())
                || !Modifier.isPublic(constructor.getDeclaringClass().getModifiers())) {
            constructor.setAccessible(true);
        }
        try {
            return constructor.newInstance(args);
        } catch (InvocationTargetException e) {
            throw e.getTargetException();
        }
    }

    public static boolean hasParameterAnnotationByName(Parameter parameter, String annotationClassName) {
        for (Annotation ann : parameter.getAnnotations()) {
            if (annotationClassName.equals(ann.annotationType().getName())) return true;
        }
        return false;
    }

    public static String getParameterAnnotationStringValue(Parameter parameter, String annotationClassName) {
        for (Annotation ann : parameter.getAnnotations()) {
            if (annotationClassName.equals(ann.annotationType().getName())) {
                try {
                    return (String) ann.annotationType().getMethod("value").invoke(ann);
                } catch (Exception ignored) {}
            }
        }
        return null;
    }
}
