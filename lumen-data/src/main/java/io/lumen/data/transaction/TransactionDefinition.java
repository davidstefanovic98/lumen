package io.lumen.data.transaction;

import io.lumen.data.annotation.Transactional;

import java.util.List;

/**
 * The transaction settings a unit of work asks for: what {@link LumenTransactionManager} needs
 * to begin, join or suspend one ({@code propagation}, {@code isolation}, {@code readOnly}), plus
 * the rules {@link TransactionTemplate} applies when the work throws.
 *
 * <p>Decoupled from {@link Transactional} so code that isn't driven by an annotation - the
 * repository layer - can ask for a transaction too; {@link #from(Transactional)} adapts one.
 */
public record TransactionDefinition(
        Propagation propagation,
        Isolation isolation,
        boolean readOnly,
        List<Class<? extends Throwable>> rollbackFor,
        List<Class<? extends Throwable>> noRollbackFor
) {

    /** {@code @Transactional}'s defaults: join or begin, default isolation, read-write. */
    public static final TransactionDefinition REQUIRED =
            new TransactionDefinition(Propagation.REQUIRED, Isolation.DEFAULT, false, List.of(), List.of());

    /** {@link #REQUIRED}, read-only - what repository read methods run with (Spring Data parity). */
    public static final TransactionDefinition READ_ONLY =
            new TransactionDefinition(Propagation.REQUIRED, Isolation.DEFAULT, true, List.of(), List.of());

    public TransactionDefinition {
        rollbackFor = List.copyOf(rollbackFor);
        noRollbackFor = List.copyOf(noRollbackFor);
    }

    public static TransactionDefinition from(Transactional annotation) {
        return new TransactionDefinition(annotation.propagation(), annotation.isolation(),
                annotation.readOnly(), List.of(annotation.rollbackFor()), List.of(annotation.noRollbackFor()));
    }

    public TransactionDefinition withPropagation(Propagation propagation) {
        return new TransactionDefinition(propagation, isolation, readOnly, rollbackFor, noRollbackFor);
    }

    /**
     * Whether work that threw {@code t} must roll back rather than commit: {@code noRollbackFor}
     * wins, then {@code rollbackFor}, then the default - unchecked exceptions and errors roll
     * back, checked exceptions commit (same as Spring).
     */
    public boolean rollbackOn(Throwable t) {
        for (Class<? extends Throwable> type : noRollbackFor) {
            if (type.isInstance(t)) return false;
        }
        for (Class<? extends Throwable> type : rollbackFor) {
            if (type.isInstance(t)) return true;
        }
        return t instanceof RuntimeException || t instanceof Error;
    }
}
