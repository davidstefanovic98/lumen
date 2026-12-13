package io.lumen.data.repository.proxy;

import io.lumen.core.interceptor.MethodInterceptor;
import io.lumen.core.interceptor.MethodInvocation;
import io.lumen.data.query.EntityMetadata;
import io.lumen.data.query.QueryParser;
import io.lumen.data.transaction.LumenTransactionManager;
import jakarta.persistence.EntityManagerFactory;

import java.util.List;

public class JpaRepositoryInterceptor implements MethodInterceptor {
    private final List<RepositoryFragment> fragments;

    /**
     * @param transactionManager the container's {@link LumenTransactionManager}; every repository
     *                           call runs in a transaction it manages (reads read-only, writes
     *                           read-write, both joining the caller's transaction)
     */
    public JpaRepositoryInterceptor(EntityManagerFactory emf, Class<?> entityClass, QueryParser queryParser,
                                    LumenTransactionManager transactionManager) {
        // Resolved once per repository, at creation (i.e. startup): a non-entity type fails here,
        // not on the first query
        EntityMetadata entity = EntityMetadata.from(emf.getMetamodel(), entityClass);
        this.fragments = List.of(
                new JpaRepositoryExecutor(emf, entity, transactionManager),
                new SpecificationExecutor(emf, entity, transactionManager),
                new PagingAndSortingExecutor(emf, entity, transactionManager),
                new CrudRepositoryExecutor(emf, entity, transactionManager),
                new DynamicQueryExecutor(emf, entity, queryParser, transactionManager)
        );
    }

    @Override
    public Object invoke(MethodInvocation invocation) {
        var method = invocation.getMethod();
        var args = invocation.getArguments();
        return fragments.stream()
                .filter(f -> f.canHandle(method, args))
                .findFirst()
                .orElseThrow(() -> new UnsupportedOperationException("No fragment handles: " + method.getName()))
                .invoke(method, args);
    }
}
