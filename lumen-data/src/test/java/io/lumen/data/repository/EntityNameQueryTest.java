package io.lumen.data.repository;

import io.lumen.core.proxy.ProxyFactory;
import io.lumen.data.pageable.Page;
import io.lumen.data.pageable.PageRequest;
import io.lumen.data.pageable.Sort;
import io.lumen.data.query.CompositeQueryParser;
import io.lumen.data.repository.proxy.JpaRepositoryInterceptor;
import io.lumen.data.transaction.JpaTransactionManager;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import org.junit.jupiter.api.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Every JPQL string the repository layer generates must name the entity by its JPA entity name
 * ({@code @Entity(name = "Customer")}), not {@code entityClass.getSimpleName()}
 * ("RenamedEntity"), which Hibernate doesn't recognize as an entity at all.
 */
class EntityNameQueryTest {

    static EntityManagerFactory emf;
    EntityManager em;
    RenamedEntityRepository repo;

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
        em   = emf.createEntityManager();
        repo = ProxyFactory.createInterfaceProxy(
                RenamedEntityRepository.class,
                List.of(new JpaRepositoryInterceptor(RenamedEntityRepository.class, emf, new CompositeQueryParser(), new JpaTransactionManager(emf))));

        em.getTransaction().begin();
        em.persist(new RenamedEntity("Alice", 30));
        em.persist(new RenamedEntity("Bob",   25));
        em.persist(new RenamedEntity("Carol", 35));
        em.getTransaction().commit();
    }

    @AfterEach
    void teardown() {
        em.getTransaction().begin();
        em.createQuery("DELETE FROM Customer").executeUpdate();
        em.getTransaction().commit();
        em.close();
    }

    @Test
    void findAll() {
        assertEquals(3, repo.findAll().size());
    }

    @Test
    void findAllSorted() {
        List<RenamedEntity> sorted = repo.findAll(Sort.by(Sort.Direction.DESC, "age"));
        assertEquals("Carol", sorted.get(0).getName());
    }

    @Test
    void findAllPaged() {
        Page<RenamedEntity> page = repo.findAll(PageRequest.of(0, 2));
        assertEquals(3, page.getTotalElements());
        assertEquals(2, page.getContent().size());
    }

    @Test
    void count() {
        assertEquals(3, repo.count());
    }

    @Test
    void deleteAll() {
        repo.deleteAll();
        assertEquals(0, repo.count());
    }

    @Test
    void deleteAllInBatch() {
        repo.deleteAllInBatch();
        assertEquals(0, repo.count());
    }

    @Test
    void deleteAllInBatch_givenEntities_usesTheRealIdAttribute() {
        RenamedEntity bob = repo.findByName("Bob").get(0);
        repo.deleteAllInBatch(List.of(bob));
        assertEquals(2, repo.count());
        assertFalse(repo.existsByName("Bob"));
    }

    @Test
    void derivedQueries() {
        assertEquals(1, repo.findByName("Alice").size());
        assertEquals(2, repo.countByAgeGreaterThan(26));
        assertTrue(repo.existsByName("Carol"));
        assertEquals(1, repo.deleteByName("Bob"));
    }

    @Test
    void derivedPagedQuery_derivesItsCountQueryToo() {
        Page<RenamedEntity> page = repo.findByAgeGreaterThan(26, PageRequest.of(0, 1));
        assertEquals(2, page.getTotalElements());
        assertEquals(1, page.getContent().size());
    }
}
