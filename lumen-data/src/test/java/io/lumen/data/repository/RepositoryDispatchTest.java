package io.lumen.data.repository;

import io.lumen.core.proxy.ProxyFactory;
import io.lumen.data.annotation.Query;
import io.lumen.data.annotation.Transactional;
import io.lumen.data.exception.InvalidRepositoryMethodException;
import io.lumen.data.exception.PropertyResolveException;
import io.lumen.data.pageable.Page;
import io.lumen.data.pageable.Pageable;
import io.lumen.data.pageable.Sort;
import io.lumen.data.query.CompositeQueryParser;
import io.lumen.data.repository.RepositoryTransactionTest.RecordingTransactionManager;
import io.lumen.data.repository.proxy.JpaRepositoryInterceptor;
import io.lumen.data.specification.Specification;
import io.lumen.data.transaction.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import org.junit.jupiter.api.*;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Repository methods are dispatched by signature from a table built when the repository is
 * created - never by the argument values of a call - and an unimplementable method fails
 * creation (startup), not its first call.
 */
class RepositoryDispatchTest {

    interface UserRepository extends JpaRepository<TestUser, Long> {
        List<TestUser> findByName(String name);

        default List<TestUser> findAlice() { return findByName("Alice"); }

        Optional<TestUser> findById(Long id);   // redeclared with bound types: still the built-in

        @Query("SELECT u FROM TestUser u WHERE u.age >= 30")
        List<TestUser> findAll();               // @Query wins over the built-in findAll()
    }

    static EntityManagerFactory emf;
    RecordingTransactionManager tm;
    UserRepository repo;

    @BeforeAll
    static void createFactory() {
        emf = Persistence.createEntityManagerFactory("lumen-test");
    }

    @AfterAll
    static void closeFactory() {
        if (emf != null) emf.close();
    }

    @BeforeEach
    void setup() {
        tm = new RecordingTransactionManager(new JpaTransactionManager(emf));
        repo = create(UserRepository.class);
        repo.save(new TestUser("Alice", 30));
        repo.save(new TestUser("Bob", 25));
    }

    @AfterEach
    void teardown() {
        EntityManagerHolder.clear();
        EntityManager em = emf.createEntityManager();
        em.getTransaction().begin();
        em.createQuery("DELETE FROM TestUser").executeUpdate();
        em.getTransaction().commit();
        em.close();
    }

    private <R> R create(Class<R> repositoryInterface) {
        return ProxyFactory.createInterfaceProxy(repositoryInterface, List.of(
                new JpaRepositoryInterceptor(repositoryInterface, emf, new CompositeQueryParser(), tm)));
    }

    // --- signature-keyed dispatch ---------------------------------------------------------

    @Test
    void nullSortPageableOrSpecification_isRejectedClearly_notMisroutedToTheQueryParser() {
        assertEquals("Sort must not be null",
                assertThrows(IllegalArgumentException.class, () -> repo.findAll((Sort) null)).getMessage());
        assertEquals("Pageable must not be null",
                assertThrows(IllegalArgumentException.class, () -> repo.findAll((Pageable) null)).getMessage());
        assertEquals("Specification must not be null",
                assertThrows(IllegalArgumentException.class, () -> repo.findAll((Specification<TestUser>) null)).getMessage());
        assertEquals("Specification must not be null",
                assertThrows(IllegalArgumentException.class, () -> repo.count((Specification<TestUser>) null)).getMessage());
    }

    @Test
    void sameNameDifferentSignature_reachesTheRightOperation() {
        Specification<TestUser> named = (root, query, cb) -> cb.equal(root.get("name"), "Bob");

        assertEquals(2, repo.count());
        assertEquals(1, repo.count(named));

        repo.delete(named);
        assertEquals(1, repo.count());

        repo.delete(repo.findByName("Alice").getFirst());
        assertEquals(0, repo.count());
    }

    @Test
    void redeclaredBuiltIn_withBoundTypes_runsTheBuiltIn() {
        Long id = repo.findByName("Alice").getFirst().getId();
        assertEquals("Alice", repo.findById(id).orElseThrow().getName());
    }

    @Test
    void queryAnnotation_onARedeclaredBuiltIn_runsTheQuery() {
        assertEquals(List.of("Alice"), repo.findAll().stream().map(TestUser::getName).toList());
        // the other findAll overloads are untouched
        assertEquals(2, repo.findAll(Sort.by("name")).size());
    }

    // --- default and Object methods -------------------------------------------------------

    @Test
    void defaultMethod_runsItsBody() {
        assertEquals(List.of("Alice"), repo.findAlice().stream().map(TestUser::getName).toList());
    }

    @Test
    void objectMethods_work() {
        UserRepository other = create(UserRepository.class);
        assertEquals(repo, repo);
        assertNotEquals(repo, other);
        assertEquals(System.identityHashCode(repo), repo.hashCode());
        assertNotNull(repo.toString());
    }

    // --- fail at creation -----------------------------------------------------------------

    interface TypoRepository extends JpaRepository<TestUser, Long> {
        List<TestUser> findByNmae(String name);
    }

    interface UnparseableRepository extends JpaRepository<TestUser, Long> {
        List<TestUser> fetchEverything();
    }

    interface NotAnOverrideRepository extends JpaRepository<TestUser, Long> {
        void delete(Long id); // Long is not T (TestUser): not CrudRepository.delete, and no "By"
    }

    @Test
    void derivedQueryTypo_failsCreation_namingTheRepositoryMethod() {
        var ex = assertThrows(InvalidRepositoryMethodException.class, () -> create(TypoRepository.class));
        assertTrue(ex.getMessage().startsWith("Invalid repository method TypoRepository.findByNmae(String)"), ex.getMessage());
        assertInstanceOf(PropertyResolveException.class, ex.getCause());
    }

    @Test
    void methodThatIsNoQueryNoBuiltInAndNoDefault_failsCreation() {
        var ex = assertThrows(InvalidRepositoryMethodException.class, () -> create(UnparseableRepository.class));
        assertTrue(ex.getMessage().contains("fetchEverything"), ex.getMessage());
    }

    @Test
    void assignableButNotOverridingParameter_isNotDispatchedToTheBuiltIn() {
        var ex = assertThrows(InvalidRepositoryMethodException.class, () -> create(NotAnOverrideRepository.class));
        assertTrue(ex.getMessage().contains("delete(Long)"), ex.getMessage());
    }

    // --- @Transactional on repository methods ---------------------------------------------

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    interface AuditedRepository extends JpaRepository<TestUser, Long> {
        List<TestUser> findByAge(int age);

        @Transactional(isolation = Isolation.SERIALIZABLE)
        List<TestUser> findByName(String name);
    }

    @Test
    void transactionalOnRepositoryMethod_replacesTheDefault() {
        AuditedRepository audited = create(AuditedRepository.class);

        audited.findByName("Alice");
        assertEquals(Isolation.SERIALIZABLE, tm.last().isolation());
        assertEquals(Propagation.REQUIRED, tm.last().propagation());
        assertFalse(tm.last().readOnly());
    }

    @Test
    void transactionalOnRepositoryInterface_appliesToItsOwnMethods_notToInheritedBuiltIns() {
        AuditedRepository audited = create(AuditedRepository.class);

        audited.findByAge(30);
        assertEquals(Propagation.REQUIRES_NEW, tm.last().propagation());

        audited.count();
        assertEquals(TransactionDefinition.READ_ONLY, tm.last(), "built-in methods keep their default");
    }

    // --- parse once -----------------------------------------------------------------------

    interface PagedRepository extends JpaRepository<TestUser, Long> {
        Page<TestUser> findByAgeGreaterThan(int age, Pageable pageable);
    }

    @Test
    void nullPageable_inADerivedPagedQuery_isRejectedClearly() {
        PagedRepository paged = create(PagedRepository.class);
        assertEquals("Pageable must not be null",
                assertThrows(IllegalArgumentException.class, () -> paged.findByAgeGreaterThan(1, null)).getMessage());
    }
}
