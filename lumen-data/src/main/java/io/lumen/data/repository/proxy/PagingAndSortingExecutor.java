package io.lumen.data.repository.proxy;

import io.lumen.data.pageable.Page;
import io.lumen.data.pageable.PageImpl;
import io.lumen.data.pageable.Pageable;
import io.lumen.data.pageable.Sort;
import io.lumen.data.query.EntityMetadata;
import jakarta.persistence.EntityManagerFactory;

import java.lang.reflect.Method;
import java.util.List;

public class PagingAndSortingExecutor extends AbstractRepositoryExecutor {

    public PagingAndSortingExecutor(EntityManagerFactory emf, EntityMetadata entity) {
        super(emf, entity);
    }

    @Override
    public boolean canHandle(Method method, Object[] args) {
        if (!"findAll".equals(method.getName())) return false;
        if (args == null || args.length == 0) return true;
        return args[0] instanceof Sort || args[0] instanceof Pageable;
    }

    @Override
    public Object invoke(Method method, Object[] args) {
        if (args == null || args.length == 0) return findAll();
        if (args[0] instanceof Pageable pageable) return findAllPaged(pageable);
        if (args[0] instanceof Sort sort) return findAllSorted(sort);
        throw new UnsupportedOperationException();
    }

    private List<?> findAll() {
        return inTransaction(() -> em().createQuery(entity.selectAll(), entityClass)
                .getResultList());
    }

    private List<?> findAllSorted(Sort sort) {
        return inTransaction(() -> em().createQuery(entity.selectAll() + orderByClause(sort), entityClass)
                .getResultList());
    }

    private Page<?> findAllPaged(Pageable pageable) {
        return inTransaction(() -> {
            long total = em().createQuery(entity.countAll(), Long.class)
                    .getSingleResult();
            List<?> content = em().createQuery(entity.selectAll() + orderByClause(pageable.getSort()), entityClass)
                    .setFirstResult(firstResultOf(pageable))
                    .setMaxResults(pageable.getPageSize())
                    .getResultList();
            return new PageImpl<>(content, pageable, total);
        });
    }
}