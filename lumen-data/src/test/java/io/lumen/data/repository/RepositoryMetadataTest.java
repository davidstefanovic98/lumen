package io.lumen.data.repository;

import io.lumen.data.pageable.Sort;
import io.lumen.data.specification.Specification;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class RepositoryMetadataTest {

    static class User {}

    interface DirectRepository extends JpaRepository<User, Long> {}

    @Test
    void directlyParameterizedRepository_resolvesNormally() {
        assertEquals(User.class, entityOf(DirectRepository.class));
    }

    interface BaseRepo<T> extends JpaRepository<T, Long> {}
    interface OneLevelRepository extends BaseRepo<User> {}

    @Test
    void oneLevelOfIndirection_resolvesEntityType() {
        assertEquals(User.class, entityOf(OneLevelRepository.class));
    }

    // Regression: an intermediate interface that already binds the entity concretely, then
    // extended raw one more level down — UserRepository.getGenericInterfaces() alone isn't even
    // a ParameterizedType here, so a single-level check finds nothing and used to throw.
    interface UserOps extends BaseRepo<User> {}
    interface PassThroughRepository extends UserOps {}

    @Test
    void nonGenericIntermediateInterfaceExtendedRaw_stillResolvesEntityType() {
        assertEquals(User.class, entityOf(PassThroughRepository.class));
    }

    interface AuditableRepo<T, ID> extends BaseRepoTwoParams<T, ID> {}
    interface BaseRepoTwoParams<T, ID> extends JpaRepository<T, ID> {}
    interface ThreeLevelRepository extends AuditableRepo<User, Long> {}

    @Test
    void multipleLevelsOfIndirection_resolvesEntityType() {
        assertEquals(User.class, entityOf(ThreeLevelRepository.class));
    }

    interface NotARepository {}

    @Test
    void unrelatedInterface_throwsWithClearMessage() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> entityOf(NotARepository.class));
        assertEquals("Could not resolve entity type for " + NotARepository.class.getName(), ex.getMessage());
    }

    private static Class<?> entityOf(Class<?> repositoryInterface) {
        return RepositoryMetadata.of(repositoryInterface).entityClass();
    }

    // -----------------------------------------------------------------------
    // overrides(): Java's override rule against the repository's own type bindings
    // -----------------------------------------------------------------------

    interface RedeclaringRepository extends JpaRepository<User, Long> {
        Optional<User> findById(Long id);          // overrides findById(ID)
        void delete(Long id);                      // does NOT override delete(T): T is User
        java.util.List<User> findAll(Sort sort);   // overrides PagingAndSortingRepository.findAll(Sort)
    }

    private final RepositoryMetadata redeclaring = RepositoryMetadata.of(RedeclaringRepository.class);

    @Test
    void inheritedMethod_overridesItself() throws Exception {
        Method save = CrudRepository.class.getMethod("save", Object.class);
        assertTrue(redeclaring.overrides(save, save));
    }

    @Test
    void redeclarationWithBoundTypes_overridesTheGenericBaseMethod() throws Exception {
        assertTrue(redeclaring.overrides(
                RedeclaringRepository.class.getMethod("findById", Long.class),
                CrudRepository.class.getMethod("findById", Object.class)));
        assertTrue(redeclaring.overrides(
                RedeclaringRepository.class.getMethod("findAll", Sort.class),
                PagingAndSortingRepository.class.getMethod("findAll", Sort.class)));
    }

    @Test
    void assignableButDifferentlyBoundParameter_isNotAnOverride() throws Exception {
        // Long is assignable to delete(T)'s erasure (Object), but T is User here
        assertFalse(redeclaring.overrides(
                RedeclaringRepository.class.getMethod("delete", Long.class),
                CrudRepository.class.getMethod("delete", Object.class)));
    }

    @Test
    void sameNameDifferentParameterType_isNotAnOverride() throws Exception {
        assertFalse(redeclaring.overrides(
                RedeclaringRepository.class.getMethod("findAll", Sort.class),
                io.lumen.data.specification.JpaSpecificationExecutor.class.getMethod("findAll", Specification.class)));
    }

    @Test
    void bindingThroughAnIntermediateInterface_isFollowed() throws Exception {
        interface Intermediate<E, K> extends JpaRepository<E, K> {}
        interface Leaf extends Intermediate<User, Long> {
            Optional<User> findById(Long id);
        }
        assertTrue(RepositoryMetadata.of(Leaf.class).overrides(
                Leaf.class.getMethod("findById", Long.class),
                CrudRepository.class.getMethod("findById", Object.class)));
    }
}
