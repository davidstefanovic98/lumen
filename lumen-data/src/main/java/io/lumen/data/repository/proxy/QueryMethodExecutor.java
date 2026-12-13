package io.lumen.data.repository.proxy;

import io.lumen.data.annotation.Param;
import io.lumen.data.pageable.Page;
import io.lumen.data.pageable.PageImpl;
import io.lumen.data.pageable.Pageable;
import io.lumen.data.query.CountQueryDeriver;
import io.lumen.data.query.EntityMetadata;
import io.lumen.data.query.QueryDescriptor;
import io.lumen.data.query.QueryParser;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.NoResultException;
import jakarta.persistence.Query;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Optional;

/**
 * Implements query methods: {@code @Query}-annotated ones and derived ones
 * ({@code findByName}, {@code countByStatus}, ...). Each method's query is parsed once, in
 * {@link #operationFor(Method)} when the repository is created, so an unparseable method fails
 * startup and calls don't re-parse.
 */
public class QueryMethodExecutor extends AbstractRepositoryExecutor {
    private final QueryParser queryParser;

    public QueryMethodExecutor(EntityManagerFactory emf, EntityMetadata entity, QueryParser queryParser) {
        super(emf, entity);
        this.queryParser = queryParser;
    }

    /** Parses {@code method}'s query; throws if it has none or it can't be parsed. */
    public RepositoryOperation operationFor(Method method) {
        QueryDescriptor descriptor = queryParser.parse(method, entity);
        ParameterBinding binding = ParameterBinding.of(method, descriptor.namedParams());
        Class<?> returnType = method.getReturnType();

        if (descriptor.modifying() || descriptor.queryType() == QueryDescriptor.QueryType.DELETE) {
            return RepositoryOperation.write(args -> {
                Query query = descriptor.isNative()
                        ? em().createNativeQuery(descriptor.query())
                        : em().createQuery(descriptor.query());
                bind(query, binding, args);
                return affectedRows(query.executeUpdate(), returnType);
            });
        }

        return switch (descriptor.queryType()) {
            case COUNT -> RepositoryOperation.read(args -> {
                var query = em().createQuery(descriptor.query(), Long.class);
                bind(query, binding, args);
                return query.getSingleResult();
            });
            case EXISTS -> RepositoryOperation.read(args -> {
                var query = em().createQuery(descriptor.query(), Long.class);
                bind(query, binding, args);
                return query.getSingleResult() > 0;
            });
            default -> Page.class.isAssignableFrom(returnType)
                    ? pagedSelect(descriptor, binding)
                    : select(descriptor, binding, returnType);
        };
    }

    private RepositoryOperation select(QueryDescriptor descriptor, ParameterBinding binding, Class<?> returnType) {
        boolean many = Iterable.class.isAssignableFrom(returnType);
        boolean optional = returnType == Optional.class;
        return RepositoryOperation.read(args -> {
            Query query = descriptor.isNative()
                    ? em().createNativeQuery(descriptor.query(), entityClass)
                    : em().createQuery(descriptor.query(), entityClass);
            bind(query, binding, args);
            if (many) return query.getResultList();

            Object result = null;
            try {
                result = query.getSingleResult();
            } catch (NoResultException ignored) {}
            return optional ? Optional.ofNullable(result) : result;
        });
    }

    private RepositoryOperation pagedSelect(QueryDescriptor descriptor, ParameterBinding binding) {
        String countJpql = descriptor.countQuery() != null
                ? descriptor.countQuery()
                : CountQueryDeriver.derive(descriptor.query());
        boolean hasOrderBy = descriptor.query().toUpperCase().contains("ORDER BY");

        return RepositoryOperation.read(args -> {
            Pageable pageable = findPageable(args);

            var countQuery = em().createQuery(countJpql, Long.class);
            bind(countQuery, binding, args);
            long total = countQuery.getSingleResult();

            String dataJpql = descriptor.query();
            if (pageable.getSort().isSorted() && !hasOrderBy) {
                dataJpql = dataJpql + orderByClause(pageable.getSort());
            }
            Query dataQuery = descriptor.isNative()
                    ? em().createNativeQuery(dataJpql, entityClass)
                    : em().createQuery(dataJpql, entityClass);
            bind(dataQuery, binding, args);
            dataQuery.setFirstResult(firstResultOf(pageable));
            dataQuery.setMaxResults(pageable.getPageSize());

            return new PageImpl<>(dataQuery.getResultList(), pageable, total);
        });
    }

    private static Object affectedRows(int affected, Class<?> returnType) {
        if (returnType == void.class || returnType == Void.class) return null;
        if (returnType == long.class || returnType == Long.class) return (long) affected;
        return affected;
    }

    private static Pageable findPageable(Object[] args) {
        if (args != null) {
            for (Object arg : args) {
                if (arg instanceof Pageable p) return p;
            }
        }
        throw new IllegalArgumentException("Pageable must not be null");
    }

    /**
     * How a method's arguments bind to its query, worked out once from its signature: by JPQL
     * name ({@code @Param} or the {@code -parameters} name) or by position ({@code ?1}, ...).
     * {@code Pageable} parameters are skipped by declared type, so a {@code null} one is never
     * bound as a query parameter.
     */
    private record ParameterBinding(String[] names, boolean[] skipped) {
        static ParameterBinding of(Method method, boolean named) {
            Parameter[] parameters = method.getParameters();
            String[] names = named ? new String[parameters.length] : null;
            boolean[] skipped = new boolean[parameters.length];
            for (int i = 0; i < parameters.length; i++) {
                skipped[i] = Pageable.class.isAssignableFrom(parameters[i].getType());
                if (named) {
                    Param param = parameters[i].getAnnotation(Param.class);
                    names[i] = param != null ? param.value() : parameters[i].getName();
                }
            }
            return new ParameterBinding(names, skipped);
        }
    }

    private static void bind(Query query, ParameterBinding binding, Object[] args) {
        if (args == null) return;
        int position = 1;
        for (int i = 0; i < args.length; i++) {
            if (binding.skipped()[i]) continue;
            if (binding.names() != null) query.setParameter(binding.names()[i], args[i]);
            else query.setParameter(position++, args[i]);
        }
    }
}
