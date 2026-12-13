package io.lumen.data.repository;

import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.HashMap;
import java.util.Map;

/**
 * A repository interface's type information: the entity it manages and how every type variable
 * in its interface hierarchy is bound, so a method declared generically on a base interface
 * ({@code Optional<T> findById(ID id)}) can be matched against a user redeclaration with
 * concrete types ({@code Optional<User> findById(Long id)}) using Java's own override rule.
 */
public final class RepositoryMetadata {
    private static final TypeVariable<?> ENTITY_TYPE = Repository.class.getTypeParameters()[0];

    private final Class<?> repositoryInterface;
    private final Map<TypeVariable<?>, Type> bindings = new HashMap<>();
    private final Class<?> entityClass;

    private RepositoryMetadata(Class<?> repositoryInterface) {
        this.repositoryInterface = repositoryInterface;
        collectBindings(repositoryInterface);
        Type entityType = bindings.containsKey(ENTITY_TYPE) ? resolveVariables(ENTITY_TYPE) : null;
        if (!(entityType instanceof Class<?> entity)) {
            throw new IllegalArgumentException("Could not resolve entity type for " + repositoryInterface.getName());
        }
        this.entityClass = entity;
    }

    public static RepositoryMetadata of(Class<?> repositoryInterface) {
        return new RepositoryMetadata(repositoryInterface);
    }

    public Class<?> repositoryInterface() { return repositoryInterface; }

    public Class<?> entityClass() { return entityClass; }

    /**
     * Whether {@code method} (a method of this repository) is {@code baseMethod} itself or
     * overrides it: same name and, once the base method's type variables are substituted with
     * this repository's bindings, parameter types with the same erasure. Plain assignability is
     * not enough: {@code void delete(Long id)} on a {@code Repository<User, Long>} does not
     * override {@code delete(T entity)}, even though {@code Long} is assignable to its erasure.
     */
    public boolean overrides(Method method, Method baseMethod) {
        if (method.equals(baseMethod)) return true;
        if (!method.getName().equals(baseMethod.getName())) return false;
        if (!baseMethod.getDeclaringClass().isAssignableFrom(method.getDeclaringClass())) return false;

        Type[] baseParameters = baseMethod.getGenericParameterTypes();
        Class<?>[] parameters = method.getParameterTypes();
        if (baseParameters.length != parameters.length) return false;
        for (int i = 0; i < parameters.length; i++) {
            if (erasure(resolveVariables(baseParameters[i])) != parameters[i]) return false;
        }
        return true;
    }

    /**
     * Records every type-variable binding contributed on the way up from {@code node}. The same
     * interface can't be inherited twice with different arguments, so each variable has exactly
     * one binding.
     */
    private void collectBindings(Class<?> node) {
        for (Type supertype : node.getGenericInterfaces()) {
            Class<?> raw;
            if (supertype instanceof ParameterizedType pt) {
                raw = (Class<?>) pt.getRawType();
                TypeVariable<?>[] parameters = raw.getTypeParameters();
                Type[] arguments = pt.getActualTypeArguments();
                for (int i = 0; i < parameters.length; i++) {
                    bindings.put(parameters[i], arguments[i]);
                }
            } else {
                raw = (Class<?>) supertype; // extended raw: nothing to contribute at this level
            }
            collectBindings(raw);
        }
    }

    /** Follows type-variable bindings until a type that isn't a bound variable is reached. */
    private Type resolveVariables(Type type) {
        while (type instanceof TypeVariable<?> variable && bindings.containsKey(variable)) {
            type = bindings.get(variable);
        }
        return type;
    }

    private Class<?> erasure(Type type) {
        return switch (type) {
            case Class<?> c -> c;
            case ParameterizedType pt -> (Class<?>) pt.getRawType();
            case GenericArrayType at -> erasure(resolveVariables(at.getGenericComponentType())).arrayType();
            case WildcardType wt -> erasure(resolveVariables(wt.getUpperBounds()[0]));
            case TypeVariable<?> tv -> erasure(resolveVariables(tv.getBounds()[0])); // unbound: its bound
            default -> Object.class;
        };
    }
}
