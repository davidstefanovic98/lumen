package io.lumen.data.transaction;

import io.lumen.core.logging.Logger;
import io.lumen.core.logging.LoggerFactory;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.FlushModeType;

public class JpaTransactionManager implements LumenTransactionManager {

    private static final Logger logger = LoggerFactory.getLogger(JpaTransactionManager.class);

    private final EntityManagerFactory emf;

    public JpaTransactionManager(EntityManagerFactory emf) {
        this.emf = emf;
    }

    @Override
    public TransactionStatus getTransaction(TransactionDefinition definition) {
        // "in a transaction", not "an EntityManager is bound": SUPPORTS binds one without a
        // transaction, and joining that made REQUIRED writes silently vanish
        boolean inTransaction = EntityManagerHolder.isTransactionActive();

        return switch (definition.propagation()) {
            case REQUIRED -> inTransaction
                    ? joined()
                    : beginNew(definition, suspend());
            case REQUIRES_NEW -> beginNew(definition, suspend());
            case SUPPORTS -> {
                // participate in whatever scope exists, transactional or not
                if (EntityManagerHolder.isBound()) yield joined();
                EntityManager em = emf.createEntityManager();
                EntityManagerHolder.set(em);
                SimpleTransactionStatus s = new SimpleTransactionStatus(true, false);
                s.setOwnedEm(em);
                yield s;
            }
            case NOT_SUPPORTED -> {
                SimpleTransactionStatus s = new SimpleTransactionStatus(false, false);
                s.setSuspendedEm(suspend());
                yield s;
            }
            case MANDATORY -> {
                if (!inTransaction) throw new IllegalTransactionStateException(
                        "@Transactional(propagation=MANDATORY) requires an active transaction");
                yield joined();
            }
            case NEVER -> {
                if (inTransaction) throw new IllegalTransactionStateException(
                        "@Transactional(propagation=NEVER) must not be called within a transaction");
                yield new SimpleTransactionStatus(false, false);
            }
        };
    }

    @Override
    public void commit(TransactionStatus status) {
        complete(status, true);
    }

    @Override
    public void rollback(TransactionStatus status) {
        complete(status, false);
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    /**
     * Commits (unless rollback-only or {@code commit} is false) or rolls back the transaction
     * this status owns, then releases its EntityManager and resumes whatever it suspended -
     * the last two always, in {@code finally}, so a failed commit can't leave the outer
     * EntityManager unbound or its own one open. A joined status owns nothing to complete.
     */
    private void complete(TransactionStatus status, boolean commit) {
        SimpleTransactionStatus sts = (SimpleTransactionStatus) status;
        sts.markCompleted();
        try {
            EntityManager em = sts.getOwnedEm();
            if (em == null) return;
            try {
                if (sts.isTransactionStarted()) {
                    if (commit && !sts.isRollbackOnly()) em.getTransaction().commit();
                    else if (em.getTransaction().isActive()) em.getTransaction().rollback();
                }
            } finally {
                release(em, sts);
            }
        } finally {
            resume(sts);
        }
    }

    private void release(EntityManager em, SimpleTransactionStatus status) {
        try {
            if (status.isTransactionStarted() && em.getTransaction().isActive()) {
                em.getTransaction().rollback(); // a failed commit may leave it open
            }
        } catch (RuntimeException e) {
            logger.debug("Rollback after failed completion also failed — {}", e.getMessage());
        } finally {
            restoreIsolation(em, status.getPreviousIsolationLevel());
            EntityManagerHolder.clear();
            em.close();
        }
    }

    private static SimpleTransactionStatus joined() {
        return new SimpleTransactionStatus(false, true);
    }

    /** Unbinds the current EntityManager (if any) and returns it, to be resumed on completion. */
    private static EntityManager suspend() {
        EntityManager current = EntityManagerHolder.get();
        if (current != null) EntityManagerHolder.clear();
        return current;
    }

    private SimpleTransactionStatus beginNew(TransactionDefinition definition, EntityManager suspended) {
        EntityManager em = emf.createEntityManager();
        EntityManagerHolder.set(em);
        SimpleTransactionStatus status = new SimpleTransactionStatus(true, true);
        status.setOwnedEm(em);
        status.setSuspendedEm(suspended);
        try {
            status.setPreviousIsolationLevel(applyIsolation(em, definition.isolation()));
            em.getTransaction().begin();
            if (definition.readOnly()) em.setFlushMode(FlushModeType.COMMIT);
        } catch (RuntimeException e) {
            try {
                restoreIsolation(em, status.getPreviousIsolationLevel());
                EntityManagerHolder.clear();
                em.close();
            } finally {
                resume(status);
            }
            throw e;
        }
        return status;
    }

    private static void resume(SimpleTransactionStatus status) {
        if (status.getSuspendedEm() != null) {
            EntityManagerHolder.set(status.getSuspendedEm());
        }
    }

    /**
     * Changes the connection's isolation level and returns what it was before, so it can be
     * restored in {@link #restoreIsolation} once this transaction completes. Returning null means
     * "nothing to restore" (DEFAULT was requested, the level already matched, or the change
     * itself failed) — restoreIsolation treats that as a no-op.
     * <p>
     * This can't be left to whatever hands out connections: a real pool like HikariCP resets a
     * changed isolation level on its own when the connection is returned, but Hibernate's
     * built-in (non-Hikari) connection handling does not, so a SERIALIZABLE transaction here would
     * otherwise leak that isolation level into whichever transaction borrows the connection next.
     */
    private Integer applyIsolation(EntityManager em, Isolation isolation) {
        if (isolation == Isolation.DEFAULT) return null;
        try {
            org.hibernate.Session session = em.unwrap(org.hibernate.Session.class);
            final int level = isolation.jdbcLevel();
            final int[] previous = new int[1];
            session.doWork(conn -> {
                previous[0] = conn.getTransactionIsolation();
                conn.setTransactionIsolation(level);
            });
            return previous[0] == level ? null : previous[0];
        } catch (Exception e) {
            logger.debug("Could not apply isolation level {} — {}", isolation, e.getMessage());
            return null;
        }
    }

    private void restoreIsolation(EntityManager em, Integer previousLevel) {
        if (previousLevel == null) return;
        try {
            org.hibernate.Session session = em.unwrap(org.hibernate.Session.class);
            session.doWork(conn -> conn.setTransactionIsolation(previousLevel));
        } catch (Exception e) {
            logger.debug("Could not restore isolation level {} — {}", previousLevel, e.getMessage());
        }
    }
}