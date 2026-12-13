package io.lumen.data.repository.proxy;

import io.lumen.data.query.EntityMetadata;
import io.lumen.data.repository.CrudRepository;
import io.lumen.data.repository.JpaRepository;
import io.lumen.data.repository.PagingAndSortingRepository;
import io.lumen.data.repository.Repository;
import io.lumen.data.specification.JpaSpecificationExecutor;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The exhaustiveness guarantee name-and-argument dispatch never had: every method of every
 * built-in repository interface is implemented by exactly one fragment.
 */
class RepositoryFragmentCoverageTest {

    private final EntityMetadata entity = new EntityMetadata(Object.class, "Object", "id");
    private final List<RepositoryFragment> fragments = List.of(
            new CrudRepositoryExecutor(null, entity),
            new PagingAndSortingExecutor(null, entity),
            new JpaRepositoryExecutor(null, entity),
            new SpecificationExecutor(null, entity));

    @Test
    void eachFragment_implementsExactlyItsInterfacesDeclaredMethods() {
        for (RepositoryFragment fragment : fragments) {
            Set<Method> declared = Arrays.stream(fragment.implementedInterface().getDeclaredMethods())
                    .filter(m -> Modifier.isAbstract(m.getModifiers()))
                    .collect(Collectors.toSet());
            assertEquals(declared, fragment.operations().keySet(), fragment.getClass().getSimpleName());
        }
    }

    @Test
    void togetherTheFragments_coverEveryBuiltInRepositoryMethod_once() {
        Set<Method> builtIn = new HashSet<>();
        for (Class<?> iface : List.of(Repository.class, CrudRepository.class, PagingAndSortingRepository.class,
                JpaRepository.class, JpaSpecificationExecutor.class)) {
            builtIn.addAll(Arrays.asList(iface.getDeclaredMethods()));
        }

        Set<Method> implemented = new HashSet<>();
        int total = 0;
        for (RepositoryFragment fragment : fragments) {
            implemented.addAll(fragment.operations().keySet());
            total += fragment.operations().size();
        }

        assertEquals(builtIn, implemented);
        assertEquals(builtIn.size(), total, "no method may be implemented by two fragments");
    }
}
