package io.lumen.data.repository.proxy;

import io.lumen.data.pageable.Page;
import io.lumen.data.pageable.PageImpl;
import io.lumen.data.pageable.Pageable;
import io.lumen.data.pageable.Sort;
import io.lumen.data.specification.JpaSpecificationExecutor;
import io.lumen.data.specification.Specification;
import io.lumen.data.query.EntityMetadata;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.NoResultException;
import jakarta.persistence.criteria.*;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static io.lumen.data.repository.proxy.RepositoryOperation.read;
import static io.lumen.data.repository.proxy.RepositoryOperation.write;
import static java.util.Map.entry;

public class SpecificationExecutor extends AbstractRepositoryExecutor implements RepositoryFragment {

    public SpecificationExecutor(EntityManagerFactory emf, EntityMetadata entity) {
        super(emf, entity);
    }

    @Override
    public Class<?> implementedInterface() {
        return JpaSpecificationExecutor.class;
    }

    @Override
    public Map<Method, RepositoryOperation> operations() {
        Class<?> spec = JpaSpecificationExecutor.class;
        return Map.ofEntries(
                entry(method(spec, "findOne", Specification.class),                 read(args -> findOne(spec(args)))),
                entry(method(spec, "findAll", Specification.class),                 read(args -> findAll(spec(args), Sort.unsorted()))),
                entry(method(spec, "findAll", Specification.class, Pageable.class), read(args -> findAllPaged(spec(args), notNull((Pageable) args[1], "Pageable")))),
                entry(method(spec, "findAll", Specification.class, Sort.class),     read(args -> findAll(spec(args), notNull((Sort) args[1], "Sort")))),
                entry(method(spec, "count", Specification.class),                   read(args -> count(spec(args)))),
                entry(method(spec, "exists", Specification.class),                  read(args -> count(spec(args)) > 0)),
                entry(method(spec, "delete", Specification.class),                  write(args -> { delete(spec(args)); return null; }))
        );
    }

    private Specification<Object> spec(Object[] args) {
        return cast(notNull(args[0], "Specification"));
    }

    private Optional<?> findOne(Specification<Object> spec) {
        CriteriaBuilder cb = em().getCriteriaBuilder();
        CriteriaQuery<Object> query = cb.createQuery(entityType());
        Root<Object> root = query.from(entityType());
        Predicate predicate = spec.toPredicate(root, query, cb);
        if (predicate != null) query.where(predicate);
        try {
            return Optional.ofNullable(em().createQuery(query).getSingleResult());
        } catch (NoResultException e) {
            return Optional.empty();
        }
    }

    private List<?> findAll(Specification<Object> spec, Sort sort) {
        CriteriaBuilder cb = em().getCriteriaBuilder();
        CriteriaQuery<Object> query = cb.createQuery(entityType());
        Root<Object> root = query.from(entityType());
        Predicate predicate = spec.toPredicate(root, query, cb);
        if (predicate != null) query.where(predicate);
        if (sort.isSorted()) query.orderBy(toJpaOrders(sort, root, cb));
        return em().createQuery(query).getResultList();
    }

    private Page<?> findAllPaged(Specification<Object> spec, Pageable pageable) {
        long total = count(spec);
        CriteriaBuilder cb = em().getCriteriaBuilder();
        CriteriaQuery<Object> query = cb.createQuery(entityType());
        Root<Object> root = query.from(entityType());
        Predicate predicate = spec.toPredicate(root, query, cb);
        if (predicate != null) query.where(predicate);
        if (pageable.getSort().isSorted()) query.orderBy(toJpaOrders(pageable.getSort(), root, cb));
        List<?> content = em().createQuery(query)
                .setFirstResult(firstResultOf(pageable))
                .setMaxResults(pageable.getPageSize())
                .getResultList();
        return new PageImpl<>(content, pageable, total);
    }

    private long count(Specification<Object> spec) {
        CriteriaBuilder cb = em().getCriteriaBuilder();
        CriteriaQuery<Long> query = cb.createQuery(Long.class);
        Root<Object> root = query.from(entityType());
        query.select(cb.count(root));
        Predicate predicate = spec.toPredicate(root, query, cb);
        if (predicate != null) query.where(predicate);
        return em().createQuery(query).getSingleResult();
    }

    private void delete(Specification<Object> spec) {
        CriteriaBuilder cb = em().getCriteriaBuilder();
        CriteriaDelete<Object> query = cb.createCriteriaDelete(entityType());
        Root<Object> root = query.from(entityType());
        Predicate predicate = spec.toPredicate(root, null, cb);
        if (predicate != null) query.where(predicate);
        em().createQuery(query).executeUpdate();
    }
}