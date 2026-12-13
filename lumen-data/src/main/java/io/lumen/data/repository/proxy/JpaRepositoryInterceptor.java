package io.lumen.data.repository.proxy;

import io.lumen.core.interceptor.MethodInterceptor;
import io.lumen.core.interceptor.MethodInvocation;
import io.lumen.data.annotation.Query;
import io.lumen.data.annotation.Transactional;
import io.lumen.data.exception.InvalidRepositoryMethodException;
import io.lumen.data.query.EntityMetadata;
import io.lumen.data.query.QueryParser;
import io.lumen.data.repository.RepositoryMetadata;
import io.lumen.data.transaction.LumenTransactionManager;
import io.lumen.data.transaction.TransactionDefinition;
import io.lumen.data.transaction.TransactionTemplate;
import jakarta.persistence.EntityManagerFactory;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Implements a repository interface. Every method is resolved to exactly one implementation when
 * the repository is created, by signature, and kept in a dispatch table; a call only looks its
 * method up. In order:
 * <ol>
 *   <li>a {@code default} method runs its own body ({@code invocation.proceed()});</li>
 *   <li>a {@code @Query} method runs its query, even if it redeclares a built-in method;</li>
 *   <li>a built-in method ({@code save}, {@code findAll(Sort)}, ...), or a redeclaration that
 *       overrides one, runs its {@link RepositoryFragment}'s operation;</li>
 *   <li>anything else must be a derived query, parsed here.</li>
 * </ol>
 * A method none of these can implement fails creation (i.e. startup) with an
 * {@link InvalidRepositoryMethodException}.
 *
 * <p>Each operation runs in its own default transaction (reads read-only, writes {@code REQUIRED},
 * both joining the caller's) unless the repository method, or the repository interface that
 * declares it, is {@code @Transactional}.
 */
public class JpaRepositoryInterceptor implements MethodInterceptor {

    /** A resolved repository method: either the default body, or an operation in a transaction. */
    private record Dispatch(TransactionDefinition transaction, RepositoryOperation.Body body) {
        static final Dispatch DEFAULT_METHOD = new Dispatch(null, null);
    }

    private final Class<?> repositoryInterface;
    private final Map<Method, Dispatch> dispatchTable;
    private final TransactionTemplate transactions;

    /**
     * @param transactionManager the container's {@link LumenTransactionManager}; every repository
     *                           operation runs in a transaction it manages
     */
    public JpaRepositoryInterceptor(Class<?> repositoryInterface, EntityManagerFactory emf, QueryParser queryParser,
                                    LumenTransactionManager transactionManager) {
        RepositoryMetadata repository = RepositoryMetadata.of(repositoryInterface);
        // Resolved from the metamodel: a non-entity type fails here, not on the first query
        EntityMetadata entity = EntityMetadata.from(emf.getMetamodel(), repository.entityClass());
        List<RepositoryFragment> fragments = List.of(
                new CrudRepositoryExecutor(emf, entity),
                new PagingAndSortingExecutor(emf, entity),
                new JpaRepositoryExecutor(emf, entity),
                new SpecificationExecutor(emf, entity)
        );
        this.repositoryInterface = repositoryInterface;
        this.dispatchTable = buildDispatchTable(repository, fragments, new QueryMethodExecutor(emf, entity, queryParser));
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        Method method = invocation.getMethod();
        Dispatch dispatch = dispatchTable.get(method);
        if (dispatch == null) {
            throw new IllegalStateException(method + " is not a method of " + repositoryInterface.getName());
        }
        if (dispatch == Dispatch.DEFAULT_METHOD) {
            return invocation.proceed();
        }
        Object[] args = invocation.getArguments();
        return transactions.execute(dispatch.transaction(), () -> dispatch.body().invoke(args));
    }

    private static Map<Method, Dispatch> buildDispatchTable(RepositoryMetadata repository,
                                                            List<RepositoryFragment> fragments,
                                                            QueryMethodExecutor queryMethods) {
        Map<Method, RepositoryOperation> builtIns = new HashMap<>();
        fragments.forEach(fragment -> builtIns.putAll(checkedOperations(fragment)));

        Class<?> repositoryInterface = repository.repositoryInterface();
        Map<Method, Dispatch> table = new HashMap<>();
        for (Method method : repositoryInterface.getMethods()) {
            if (Modifier.isStatic(method.getModifiers())) continue;
            if (method.isDefault()) {
                table.put(method, Dispatch.DEFAULT_METHOD);
                continue;
            }
            RepositoryOperation operation;
            try {
                operation = method.isAnnotationPresent(Query.class)
                        ? queryMethods.operationFor(method)
                        : builtInOperation(repository, method, builtIns);
                if (operation == null) operation = queryMethods.operationFor(method);
            } catch (InvalidRepositoryMethodException e) {
                throw e;
            } catch (RuntimeException e) {
                throw new InvalidRepositoryMethodException(repositoryInterface, method, e);
            }
            table.put(method, new Dispatch(transactionFor(method, operation), operation.body()));
        }
        return Map.copyOf(table);
    }

    /** The built-in operation {@code method} is or overrides; {@code null} if it is none. */
    private static RepositoryOperation builtInOperation(RepositoryMetadata repository, Method method,
                                                        Map<Method, RepositoryOperation> builtIns) {
        List<Method> overridden = new ArrayList<>();
        for (Method baseMethod : builtIns.keySet()) {
            if (repository.overrides(method, baseMethod)) overridden.add(baseMethod);
        }
        if (overridden.size() > 1) {
            throw new InvalidRepositoryMethodException(repository.repositoryInterface(), method,
                    "it overrides more than one built-in method: " + overridden);
        }
        return overridden.isEmpty() ? null : builtIns.get(overridden.getFirst());
    }

    /**
     * A fragment must implement exactly the abstract methods its interface declares - a gap would
     * otherwise turn a built-in method into a derived-query parse failure.
     */
    private static Map<Method, RepositoryOperation> checkedOperations(RepositoryFragment fragment) {
        Map<Method, RepositoryOperation> operations = fragment.operations();
        Set<Method> declared = Arrays.stream(fragment.implementedInterface().getDeclaredMethods())
                .filter(m -> Modifier.isAbstract(m.getModifiers()))
                .collect(Collectors.toSet());
        if (!declared.equals(operations.keySet())) {
            throw new IllegalStateException(fragment.getClass().getSimpleName() + " must implement exactly the methods of "
                    + fragment.implementedInterface().getSimpleName() + "; declared " + declared
                    + ", implemented " + operations.keySet());
        }
        return operations;
    }

    /**
     * The method's own {@code @Transactional}, else that of the interface declaring it, else the
     * operation's default. The built-in interfaces aren't annotated, so built-in methods keep
     * their read-only / {@code REQUIRED} defaults unless redeclared with an annotation.
     */
    private static TransactionDefinition transactionFor(Method method, RepositoryOperation operation) {
        Transactional transactional = method.getAnnotation(Transactional.class);
        if (transactional == null) transactional = method.getDeclaringClass().getAnnotation(Transactional.class);
        return transactional != null ? TransactionDefinition.from(transactional) : operation.transaction();
    }
}
