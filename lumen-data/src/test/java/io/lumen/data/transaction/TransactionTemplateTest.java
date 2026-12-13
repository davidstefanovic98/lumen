package io.lumen.data.transaction;

import io.lumen.data.repository.TestUser;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import org.junit.jupiter.api.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The one begin / commit-or-rollback sequence, against a real Hibernate + H2 unit, so commit-time
 * flush failures are genuine ones.
 */
class TransactionTemplateTest {

    static EntityManagerFactory emf;
    JpaTransactionManager tm;
    TransactionTemplate template;
    Long userId;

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
        tm = new JpaTransactionManager(emf);
        template = new TransactionTemplate(tm);
        EntityManager em = emf.createEntityManager();
        em.getTransaction().begin();
        TestUser user = new TestUser("ok", 1);
        em.persist(user);
        em.getTransaction().commit();
        em.close();
        userId = user.getId();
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

    private static TransactionDefinition def(Propagation propagation) {
        return TransactionDefinition.REQUIRED.withPropagation(propagation);
    }

    /** Makes the commit-time flush fail: a deferred UPDATE that violates the column length. */
    private Object breakFlushOnCommit() throws Exception {
        TestUser loaded = EntityManagerHolder.get().find(TestUser.class, userId);
        var name = TestUser.class.getDeclaredField("name");
        name.setAccessible(true);
        name.set(loaded, "x".repeat(300));
        return null;
    }

    private long countUsers() {
        EntityManager em = emf.createEntityManager();
        try {
            return em.createQuery("SELECT COUNT(u) FROM TestUser u", Long.class).getSingleResult();
        } finally {
            em.close();
        }
    }

    @Test
    void commitFailure_surfacesTheRealException_notAnNpeFromASecondRollback() {
        // Used to be: commit() failed, its finally closed the EM and cleared the holder, then the
        // interceptor called rollback() on the same status → NullPointerException, real cause lost
        Throwable thrown = assertThrows(Throwable.class,
                () -> template.execute(TransactionDefinition.REQUIRED, this::breakFlushOnCommit));

        assertFalse(thrown instanceof NullPointerException, () -> "got " + thrown);
        assertNull(EntityManagerHolder.get(), "a failed commit must still unbind its EntityManager");
    }

    @Test
    void requiresNew_commitFailure_stillResumesTheOuterEntityManager() throws Throwable {
        template.execute(TransactionDefinition.REQUIRED, () -> {
            EntityManager outer = EntityManagerHolder.get();

            assertThrows(Throwable.class,
                    () -> template.execute(def(Propagation.REQUIRES_NEW), this::breakFlushOnCommit));

            assertSame(outer, EntityManagerHolder.get(),
                    "outer EntityManager must be re-bound even when the inner commit fails");
            assertTrue(outer.getTransaction().isActive());
            return null;
        });
    }

    @Test
    void supportsWithoutTransaction_innerRequiredWriteIsCommitted() throws Throwable {
        // Used to be silently lost: SUPPORTS binds an EntityManager without a transaction, and
        // REQUIRED treated "an EntityManager is bound" as "a transaction is active" and joined it
        template.execute(def(Propagation.SUPPORTS), () ->
                template.execute(TransactionDefinition.REQUIRED, () -> {
                    assertTrue(EntityManagerHolder.isTransactionActive());
                    EntityManagerHolder.get().persist(new TestUser("written", 2));
                    return null;
                }));

        assertEquals(2, countUsers());
    }

    @Test
    void supportsWithoutTransaction_mandatoryThrows_neverSucceeds() throws Throwable {
        template.execute(def(Propagation.SUPPORTS), () -> {
            assertThrows(IllegalTransactionStateException.class,
                    () -> template.execute(def(Propagation.MANDATORY), () -> null));
            assertEquals("ran", template.execute(def(Propagation.NEVER), () -> "ran"));
            return null;
        });
    }

    @Test
    void callbackException_rollsBackByDefault() {
        assertThrows(IllegalStateException.class, () -> template.execute(TransactionDefinition.REQUIRED, () -> {
            EntityManagerHolder.get().persist(new TestUser("rolled-back", 3));
            throw new IllegalStateException("boom");
        }));
        assertEquals(1, countUsers());
    }

    @Test
    void callbackException_noRollbackFor_commits() {
        var def = new TransactionDefinition(Propagation.REQUIRED, Isolation.DEFAULT, false,
                List.of(), List.of(IllegalStateException.class));
        assertThrows(IllegalStateException.class, () -> template.execute(def, () -> {
            EntityManagerHolder.get().persist(new TestUser("kept", 3));
            throw new IllegalStateException("boom");
        }));
        assertEquals(2, countUsers());
    }

    @Test
    void checkedException_commitsUnlessRollbackFor() {
        var rollbackForChecked = new TransactionDefinition(Propagation.REQUIRED, Isolation.DEFAULT, false,
                List.of(Exception.class), List.of());
        assertFalse(TransactionDefinition.REQUIRED.rollbackOn(new Exception()));
        assertTrue(rollbackForChecked.rollbackOn(new Exception()));
        assertTrue(TransactionDefinition.REQUIRED.rollbackOn(new IllegalStateException()));
        assertTrue(TransactionDefinition.REQUIRED.rollbackOn(new AssertionError()));
    }

    @Test
    void completingAStatusTwice_isRejected() {
        TransactionStatus status = tm.getTransaction(TransactionDefinition.REQUIRED);
        tm.commit(status);
        assertThrows(IllegalTransactionStateException.class, () -> tm.rollback(status));
        assertThrows(IllegalTransactionStateException.class, () -> tm.commit(status));
    }
}
