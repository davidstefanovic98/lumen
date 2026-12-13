package io.lumen.data.transaction;

import jakarta.persistence.EntityManager;

/**
 * The thread's current {@link EntityManager}. Being bound and having a transaction are two
 * different things: {@code Propagation.SUPPORTS} with no surrounding transaction binds an
 * EntityManager without beginning one. Decisions about joining a transaction must use
 * {@link #isTransactionActive()}; treating "bound" as "in a transaction" made a REQUIRED write
 * inside such a scope join a transaction that didn't exist and never be written.
 */
public final class EntityManagerHolder {

    private static final ThreadLocal<EntityManager> HOLDER = new ThreadLocal<>();

    private EntityManagerHolder() {}

    public static void set(EntityManager em)  { HOLDER.set(em); }
    public static EntityManager get()         { return HOLDER.get(); }
    public static void clear()                { HOLDER.remove(); }

    /** Whether an EntityManager is bound to this thread, with or without a transaction. */
    public static boolean isBound()           { return HOLDER.get() != null; }

    /** Whether the bound EntityManager has an active transaction. */
    public static boolean isTransactionActive() {
        EntityManager em = HOLDER.get();
        return em != null && em.getTransaction().isActive();
    }
}
