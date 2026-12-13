package io.lumen.data.transaction;

public interface LumenTransactionManager {

    /**
     * Begin, join, or suspend a transaction according to the definition's propagation and
     * isolation settings.
     */
    TransactionStatus getTransaction(TransactionDefinition definition);

    /**
     * Completes the transaction: commits it (or rolls it back if the status is rollback-only),
     * then resumes whatever it suspended. Each status can be completed only once, by this or
     * {@link #rollback}; if the commit fails, cleanup and resumption have still happened.
     */
    void commit(TransactionStatus status);

    /** Rolls the transaction back, then resumes whatever it suspended. Completes the status. */
    void rollback(TransactionStatus status);
}
