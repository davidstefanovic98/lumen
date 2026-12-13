package io.lumen.data.repository.proxy;

import io.lumen.data.transaction.TransactionDefinition;

/**
 * The implementation of one repository method, resolved once when the repository is created:
 * the work itself and the transaction it runs in unless the repository method declares its own
 * {@code @Transactional}. The body runs with the transaction's EntityManager already bound.
 */
public record RepositoryOperation(TransactionDefinition transaction, Body body) {

    @FunctionalInterface
    public interface Body {
        Object invoke(Object[] args);
    }

    /** A read: read-only, joining the caller's transaction (Spring Data's default for reads). */
    public static RepositoryOperation read(Body body) {
        return new RepositoryOperation(TransactionDefinition.READ_ONLY, body);
    }

    /** A write: read-write {@code REQUIRED}, joining the caller's transaction. */
    public static RepositoryOperation write(Body body) {
        return new RepositoryOperation(TransactionDefinition.REQUIRED, body);
    }
}
