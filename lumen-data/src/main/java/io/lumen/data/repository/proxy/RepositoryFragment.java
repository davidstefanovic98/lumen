package io.lumen.data.repository.proxy;

import java.lang.reflect.Method;
import java.util.Map;

/**
 * Implements one built-in repository interface ({@code CrudRepository},
 * {@code PagingAndSortingRepository}, {@code JpaRepository}, {@code JpaSpecificationExecutor}).
 * Dispatch is by method signature, decided once when a repository is created, never by the
 * argument values of a call: {@link JpaRepositoryInterceptor} maps each repository method to the
 * operation of the base method it is or overrides.
 */
public interface RepositoryFragment {

    /** The base interface this fragment implements; only its own declared methods, not inherited ones. */
    Class<?> implementedInterface();

    /**
     * An operation for every abstract method declared by {@link #implementedInterface()}, keyed by
     * that {@link Method}. Checked to be complete when a repository is created.
     */
    Map<Method, RepositoryOperation> operations();
}
