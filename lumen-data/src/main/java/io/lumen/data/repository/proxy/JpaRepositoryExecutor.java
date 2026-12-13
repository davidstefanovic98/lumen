package io.lumen.data.repository.proxy;

import io.lumen.data.query.EntityMetadata;
import io.lumen.data.repository.JpaRepository;
import jakarta.persistence.EntityManagerFactory;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.lumen.data.repository.proxy.RepositoryOperation.read;
import static io.lumen.data.repository.proxy.RepositoryOperation.write;
import static java.util.Map.entry;

public class JpaRepositoryExecutor extends AbstractRepositoryExecutor implements RepositoryFragment {

    public JpaRepositoryExecutor(EntityManagerFactory emf, EntityMetadata entity) {
        super(emf, entity);
    }

    @Override
    public Class<?> implementedInterface() {
        return JpaRepository.class;
    }

    @Override
    public Map<Method, RepositoryOperation> operations() {
        Class<?> jpa = JpaRepository.class;
        return Map.ofEntries(
                entry(method(jpa, "flush"),                            write(args -> { em().flush(); return null; })),
                entry(method(jpa, "saveAndFlush", Object.class),       write(args -> { Object r = em().merge(args[0]); em().flush(); return r; })),
                entry(method(jpa, "saveAllAndFlush", Iterable.class),  write(args -> { var r = saveAll((Iterable<?>) args[0]); em().flush(); return r; })),
                entry(method(jpa, "deleteAllInBatch"),                 write(args -> { em().createQuery(entity.deleteAll()).executeUpdate(); return null; })),
                entry(method(jpa, "deleteAllInBatch", Iterable.class), write(args -> { deleteAllInBatch((Iterable<?>) args[0]); return null; })),
                entry(method(jpa, "getReferenceById", Object.class),   read(args -> em().getReference(entityClass, args[0])))
        );
    }

    /**
     * Unlike {@code CrudRepositoryExecutor.deleteAll(Iterable)}, which loads and removes each
     * entity individually to preserve cascade/lifecycle callbacks (matching Spring Data's own
     * split between {@code deleteAll} and {@code deleteAllInBatch}), this is the batched variant:
     * a single bulk {@code DELETE ... WHERE id IN (...)} that bypasses the persistence context
     * entirely — no cascades, no {@code @PreRemove}/{@code @PostRemove}, but one round trip
     * regardless of collection size.
     */
    private void deleteAllInBatch(Iterable<?> entities) {
        List<Object> ids = new ArrayList<>();
        for (Object entity : entities) {
            ids.add(emf.getPersistenceUnitUtil().getIdentifier(entity));
        }
        if (ids.isEmpty()) return;

        em().createQuery(entity.deleteAll() + " WHERE " + EntityMetadata.ALIAS + "." + entity.idAttributeName() + " IN :ids")
                .setParameter("ids", ids)
                .executeUpdate();
    }
}
