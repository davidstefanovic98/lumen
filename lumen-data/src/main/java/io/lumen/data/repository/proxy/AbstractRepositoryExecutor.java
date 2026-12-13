package io.lumen.data.repository.proxy;

import io.lumen.data.pageable.Pageable;
import io.lumen.data.pageable.Sort;
import io.lumen.data.query.EntityMetadata;
import io.lumen.data.transaction.EntityManagerHolder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Root;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Shared helpers for the repository executors. Executors only produce
 * {@link RepositoryOperation}s; the transaction each one runs in is applied by
 * {@link JpaRepositoryInterceptor}, which binds the EntityManager that {@link #em()} returns.
 */
abstract class AbstractRepositoryExecutor {
    protected final EntityManagerFactory emf;
    protected final EntityMetadata entity;
    protected final Class<?> entityClass;

    protected AbstractRepositoryExecutor(EntityManagerFactory emf, EntityMetadata entity) {
        this.emf = emf;
        this.entity = entity;
        this.entityClass = entity.javaType();
    }

    protected EntityManager em() {
        EntityManager em = EntityManagerHolder.get();
        if (em == null)
            throw new IllegalStateException("No EntityManager bound to thread - repository operations run inside the transaction JpaRepositoryInterceptor opens");
        return em;
    }

    /** {@code iface}'s own method {@code name(parameterTypes)}: the key of a fragment's operation. */
    protected static Method method(Class<?> iface, String name, Class<?>... parameterTypes) {
        try {
            return iface.getDeclaredMethod(name, parameterTypes);
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(iface.getSimpleName() + " has no method " + name, e);
        }
    }

    /**
     * Rejects a {@code null} {@code Sort}/{@code Pageable}/{@code Specification} with a clear
     * message (Spring Data does the same) instead of a {@code NullPointerException} from deep
     * inside query building.
     */
    protected static <T> T notNull(T argument, String name) {
        if (argument == null) throw new IllegalArgumentException(name + " must not be null");
        return argument;
    }

    @SuppressWarnings("unchecked")
    protected <T> T cast(Object o) { return (T) o; }

    @SuppressWarnings("unchecked")
    protected Class<Object> entityType() { return (Class<Object>) entityClass; }

    protected String orderByClause(Sort sort) {
        if (!sort.isSorted()) return "";
        return " ORDER BY " + sort.getOrders().stream()
                .map(o -> EntityMetadata.ALIAS + "." + o.getProperty() + " " + o.getDirection().name())
                .collect(Collectors.joining(", "));
    }

    protected List<Order> toJpaOrders(Sort sort, Root<?> root, CriteriaBuilder cb) {
        return sort.getOrders().stream()
                .map(o -> o.getDirection() == Sort.Direction.ASC
                        ? cb.asc(root.get(o.getProperty()))
                        : cb.desc(root.get(o.getProperty())))
                .toList();
    }

    @SuppressWarnings("unchecked")
    protected <T> List<T> saveAll(Iterable<?> entities) {
        List<T> result = new ArrayList<>();
        for (Object entity : entities) result.add((T) em().merge(entity));
        return result;
    }

    protected void deleteEntity(Object entity) {
        EntityManager em = em();
        em.remove(em.contains(entity) ? entity : em.merge(entity));
    }

    /**
     * Jakarta Persistence's {@code Query.setFirstResult(int)} only accepts an int, so a
     * {@code Pageable} offset that overflows it can't be honoured at all — silently truncating it
     * via a raw {@code (int)} cast would wrap around to an arbitrary (possibly negative) offset
     * and return the wrong page with no indication anything went wrong. Failing fast here surfaces
     * that as a clear, actionable error instead.
     */
    protected int firstResultOf(Pageable pageable) {
        long offset = pageable.getOffset();
        if (offset > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "Pageable offset " + offset + " (page=" + pageable.getPageNumber() +
                    ", size=" + pageable.getPageSize() + ") exceeds Integer.MAX_VALUE, " +
                    "which jakarta.persistence.Query.setFirstResult(int) cannot address");
        }
        return (int) offset;
    }
}
