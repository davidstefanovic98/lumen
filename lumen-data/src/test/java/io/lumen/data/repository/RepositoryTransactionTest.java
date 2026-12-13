package io.lumen.data.repository;

import io.lumen.core.proxy.ProxyFactory;
import io.lumen.data.pageable.PageRequest;
import io.lumen.data.query.CompositeQueryParser;
import io.lumen.data.repository.proxy.JpaRepositoryInterceptor;
import io.lumen.data.transaction.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import org.junit.jupiter.api.*;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Repository methods run through the container's {@link LumenTransactionManager} (not a private
 * begin/commit copy): reads read-only, writes plain REQUIRED, joining an outer transaction.
 */
class RepositoryTransactionTest {

    /** The real manager, recording which definition each repository call asked for. */
    static class RecordingTransactionManager implements LumenTransactionManager {
        final LumenTransactionManager delegate;
        final List<TransactionDefinition> requested = new ArrayList<>();

        RecordingTransactionManager(LumenTransactionManager delegate) { this.delegate = delegate; }

        @Override public TransactionStatus getTransaction(TransactionDefinition definition) {
            requested.add(definition);
            return delegate.getTransaction(definition);
        }
        @Override public void commit(TransactionStatus status)   { delegate.commit(status); }
        @Override public void rollback(TransactionStatus status) { delegate.rollback(status); }

        TransactionDefinition last() { return requested.getLast(); }
    }

    static EntityManagerFactory emf;
    RecordingTransactionManager tm;
    TestUserRepository repo;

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
        repo = ProxyFactory.createInterfaceProxy(TestUserRepository.class,
                List.of(new JpaRepositoryInterceptor(TestUserRepository.class, emf, new CompositeQueryParser(), tm)));
        repo.save(new TestUser("Alice", 30));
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

    @Test
    void reads_runReadOnly() {
        repo.findAll();
        assertTrue(tm.last().readOnly(), "findAll");
        repo.count();
        assertTrue(tm.last().readOnly(), "count");
        repo.findById(1L);
        assertTrue(tm.last().readOnly(), "findById");
        repo.findAll(PageRequest.of(0, 5));
        assertTrue(tm.last().readOnly(), "findAll(Pageable)");
        repo.findByName("Alice");
        assertTrue(tm.last().readOnly(), "derived find");
        repo.existsByName("Alice");
        assertTrue(tm.last().readOnly(), "derived exists");
        repo.findInAgeRange(1, 99);
        assertTrue(tm.last().readOnly(), "@Query select");
    }

    @Test
    void writes_runPlainRequired() {
        repo.save(new TestUser("Bob", 25));
        assertFalse(tm.last().readOnly(), "save");
        repo.updateAgeByName("Bob", 26);
        assertFalse(tm.last().readOnly(), "@Modifying @Query");
        repo.deleteByName("Bob");
        assertFalse(tm.last().readOnly(), "derived delete");
        repo.deleteAllInBatch();
        assertFalse(tm.last().readOnly(), "deleteAllInBatch");
        assertEquals(Propagation.REQUIRED, tm.last().propagation());
    }

    @Test
    void repositoryWrite_joinsTheOuterTransaction_andRollsBackWithIt() {
        TransactionTemplate template = new TransactionTemplate(tm);

        assertThrows(IllegalStateException.class, () -> template.execute(TransactionDefinition.REQUIRED, () -> {
            repo.save(new TestUser("Ghost", 1));
            throw new IllegalStateException("abort");
        }));

        assertFalse(repo.existsByName("Ghost"), "the repository write must roll back with the outer transaction");
    }

    @Test
    void repositoryWrite_insideNonTransactionalSupports_isPersisted() throws Throwable {
        // The data-loss bug end to end: save() used to join the SUPPORTS scope's bare EntityManager
        new TransactionTemplate(tm).execute(
                TransactionDefinition.REQUIRED.withPropagation(Propagation.SUPPORTS),
                () -> repo.save(new TestUser("Persisted", 40)));

        assertTrue(repo.existsByName("Persisted"));
    }
}
