package io.lumen.data.repository.proxy;

import io.lumen.data.pageable.Page;
import io.lumen.data.pageable.PageImpl;
import io.lumen.data.pageable.Pageable;
import io.lumen.data.pageable.Sort;
import io.lumen.data.query.EntityMetadata;
import io.lumen.data.repository.PagingAndSortingRepository;
import jakarta.persistence.EntityManagerFactory;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static io.lumen.data.repository.proxy.RepositoryOperation.read;
import static java.util.Map.entry;

public class PagingAndSortingExecutor extends AbstractRepositoryExecutor implements RepositoryFragment {

    public PagingAndSortingExecutor(EntityManagerFactory emf, EntityMetadata entity) {
        super(emf, entity);
    }

    @Override
    public Class<?> implementedInterface() {
        return PagingAndSortingRepository.class;
    }

    @Override
    public Map<Method, RepositoryOperation> operations() {
        Class<?> paging = PagingAndSortingRepository.class;
        return Map.ofEntries(
                entry(method(paging, "findAll", Sort.class),     read(args -> findAllSorted(notNull((Sort) args[0], "Sort")))),
                entry(method(paging, "findAll", Pageable.class), read(args -> findAllPaged(notNull((Pageable) args[0], "Pageable"))))
        );
    }

    private List<?> findAllSorted(Sort sort) {
        return em().createQuery(entity.selectAll() + orderByClause(sort), entityClass)
                .getResultList();
    }

    private Page<?> findAllPaged(Pageable pageable) {
        long total = em().createQuery(entity.countAll(), Long.class)
                .getSingleResult();
        List<?> content = em().createQuery(entity.selectAll() + orderByClause(pageable.getSort()), entityClass)
                .setFirstResult(firstResultOf(pageable))
                .setMaxResults(pageable.getPageSize())
                .getResultList();
        return new PageImpl<>(content, pageable, total);
    }
}
