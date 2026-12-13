package io.lumen.data;

import io.lumen.core.component.LightContainer;
import io.lumen.core.proxy.ProxyFactory;
import io.lumen.data.query.CompositeQueryParser;
import io.lumen.data.repository.proxy.JpaRepositoryInterceptor;
import io.lumen.data.transaction.LumenTransactionManager;
import jakarta.persistence.EntityManagerFactory;

import java.util.List;

public class RepositoryFactory {
    private final LightContainer container;

    public RepositoryFactory(LightContainer container) {
        this.container = container;
    }

    /**
     * Creates the repository proxy. Every method of {@code repoInterface} is resolved to its
     * implementation here (queries parsed, overrides matched), so an invalid repository method
     * fails startup instead of its first call.
     */
    public <T> T create(Class<T> repoInterface) {
        EntityManagerFactory emf = container.internals().getLightByType(EntityManagerFactory.class);
        LumenTransactionManager transactionManager =
                container.internals().getLightByType(LumenTransactionManager.class);
        var interceptor = new JpaRepositoryInterceptor(repoInterface, emf, new CompositeQueryParser(), transactionManager);
        return ProxyFactory.createInterfaceProxy(repoInterface, List.of(interceptor));
    }
}
