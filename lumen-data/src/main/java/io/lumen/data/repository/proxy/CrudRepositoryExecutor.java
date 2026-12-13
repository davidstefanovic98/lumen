package io.lumen.data.repository.proxy;

import io.lumen.data.query.EntityMetadata;
import io.lumen.data.repository.CrudRepository;
import jakarta.persistence.EntityManagerFactory;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static io.lumen.data.repository.proxy.RepositoryOperation.read;
import static io.lumen.data.repository.proxy.RepositoryOperation.write;
import static java.util.Map.entry;

public class CrudRepositoryExecutor extends AbstractRepositoryExecutor implements RepositoryFragment {

    public CrudRepositoryExecutor(EntityManagerFactory emf, EntityMetadata entity) {
        super(emf, entity);
    }

    @Override
    public Class<?> implementedInterface() {
        return CrudRepository.class;
    }

    @Override
    public Map<Method, RepositoryOperation> operations() {
        Class<?> crud = CrudRepository.class;
        return Map.ofEntries(
                entry(method(crud, "save", Object.class),          write(args -> em().merge(args[0]))),
                entry(method(crud, "saveAll", Iterable.class),     write(args -> saveAll((Iterable<?>) args[0]))),
                entry(method(crud, "findById", Object.class),      read(args -> Optional.ofNullable(em().find(entityClass, args[0])))),
                entry(method(crud, "existsById", Object.class),    read(args -> em().find(entityClass, args[0]) != null)),
                entry(method(crud, "findAll"),                     read(args -> em().createQuery(entity.selectAll(), entityClass).getResultList())),
                entry(method(crud, "findAllById", Iterable.class), read(args -> findAllById((Iterable<?>) args[0]))),
                entry(method(crud, "count"),                       read(args -> em().createQuery(entity.countAll(), Long.class).getSingleResult())),
                entry(method(crud, "deleteById", Object.class),    write(args -> { deleteById(args[0]); return null; })),
                entry(method(crud, "delete", Object.class),        write(args -> { deleteEntity(args[0]); return null; })),
                entry(method(crud, "deleteAll", Iterable.class),   write(args -> { deleteAll((Iterable<?>) args[0]); return null; })),
                entry(method(crud, "deleteAll"),                   write(args -> { em().createQuery(entity.deleteAll()).executeUpdate(); return null; }))
        );
    }

    private List<?> findAllById(Iterable<?> ids) {
        List<Object> result = new ArrayList<>();
        for (Object id : ids) {
            Object found = em().find(entityClass, id);
            if (found != null) result.add(found);
        }
        return result;
    }

    private void deleteById(Object id) {
        Object found = em().find(entityClass, id);
        if (found != null) em().remove(found);
    }

    /**
     * Loads and removes each entity individually, preserving cascades and lifecycle callbacks;
     * see {@code JpaRepository.deleteAllInBatch(Iterable)} for the single bulk DELETE.
     */
    private void deleteAll(Iterable<?> entities) {
        for (Object e : entities) deleteEntity(e);
    }
}
