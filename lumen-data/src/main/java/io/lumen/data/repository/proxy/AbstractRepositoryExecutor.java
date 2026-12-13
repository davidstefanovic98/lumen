package io.lumen.data.repository.proxy;

import io.lumen.data.pageable.Pageable;
import io.lumen.data.pageable.Sort;
import io.lumen.data.query.EntityMetadata;
import io.lumen.data.transaction.EntityManagerHolder;
import io.lumen.data.transaction.LumenTransactionManager;
import io.lumen.data.transaction.TransactionDefinition;
import io.lumen.data.transaction.TransactionTemplate;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Root;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

abstract class AbstractRepositoryExecutor implements RepositoryFragment {
    protected final EntityManagerFactory emf;
    protected final EntityMetadata entity;
    protected final Class<?> entityClass;
    private final TransactionTemplate transactions;

    /**
     * @param transactionManager the container's manager: repository calls take part in the same
     *                           transactions (propagation, isolation, rollback rules) as
     *                           {@code @Transactional} methods instead of a private begin/commit
     */
    protected AbstractRepositoryExecutor(EntityManagerFactory emf, EntityMetadata entity,
                                         LumenTransactionManager transactionManager) {
        this.emf = emf;
        this.entity = entity;
        this.entityClass = entity.javaType();
        this.transactions = new TransactionTemplate(transactionManager);
    }

    protected EntityManager em() {
        EntityManager em = EntityManagerHolder.get();
        if (em == null)
            throw new IllegalStateException("No EntityManager bound to thread — must be called within inTransaction()/inReadOnlyTransaction()");
        return em;
    }

    /**
     * Runs a write in a read-write {@code REQUIRED} transaction: joins the caller's transaction,
     * or begins (and completes) its own.
     */
    protected <T> T inTransaction(Callable<T> action) {
        return execute(TransactionDefinition.REQUIRED, action);
    }

    /** Runs a read in a read-only {@code REQUIRED} transaction (Spring Data's default for reads). */
    protected <T> T inReadOnlyTransaction(Callable<T> action) {
        return execute(TransactionDefinition.READ_ONLY, action);
    }

    private <T> T execute(TransactionDefinition definition, Callable<T> action) {
        try {
            return transactions.execute(definition, action::call);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            // JPA operations only throw unchecked exceptions; nothing here declares a checked one
            throw new IllegalStateException("Repository operation failed", t);
        }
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
