package io.lumen.data.transaction;

/**
 * Runs work inside a transaction obtained from a {@link LumenTransactionManager}: the one
 * begin / commit-or-rollback sequence in lumen-data. {@code @Transactional} methods
 * ({@link TransactionalInterceptor}) and repository methods both go through it, so a fix to
 * transaction boundaries can no longer reach only one of them (the repository layer used to
 * hand-roll its own begin/commit with no isolation, read-only or rollback rules at all).
 *
 * <p>Each status is completed exactly once. If the work throws, the definition's
 * {@linkplain TransactionDefinition#rollbackOn rollback rules} pick rollback or commit and the
 * work's exception is rethrown. If completing then fails as well, that failure is what the caller
 * sees (the data's fate is what matters), with the work's exception attached as suppressed. A
 * failing commit after successful work propagates as-is: the manager has already cleaned up, and
 * rolling the same status back again used to replace the real exception with an NPE.
 */
public final class TransactionTemplate {

    @FunctionalInterface
    public interface TransactionCallback<T> {
        T doInTransaction() throws Throwable;
    }

    private final LumenTransactionManager transactionManager;

    public TransactionTemplate(LumenTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    public <T> T execute(TransactionDefinition definition, TransactionCallback<T> action) throws Throwable {
        TransactionStatus status = transactionManager.getTransaction(definition);
        T result;
        try {
            result = action.doInTransaction();
        } catch (Throwable failure) {
            try {
                if (definition.rollbackOn(failure)) transactionManager.rollback(status);
                else transactionManager.commit(status);
            } catch (Throwable completionFailure) {
                completionFailure.addSuppressed(failure);
                throw completionFailure;
            }
            throw failure;
        }
        if (status.isRollbackOnly()) transactionManager.rollback(status);
        else transactionManager.commit(status);
        return result;
    }
}
