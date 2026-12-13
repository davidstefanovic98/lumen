package io.lumen.data.query;

import io.lumen.data.repository.RenamedEntity;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EntityMetadataTest {

    static EntityManagerFactory emf;

    @BeforeAll
    static void createFactory() {
        emf = Persistence.createEntityManagerFactory("lumen-test");
    }

    @AfterAll
    static void closeFactory() {
        if (emf != null) emf.close();
    }

    @Test
    void resolvesEntityNameAndIdAttributeFromTheMetamodel() {
        EntityMetadata metadata = EntityMetadata.from(emf.getMetamodel(), RenamedEntity.class);

        assertEquals("Customer", metadata.entityName());
        assertEquals("customerId", metadata.idAttributeName());
        assertEquals("SELECT e FROM Customer e", metadata.selectAll());
        assertEquals("SELECT COUNT(e) FROM Customer e", metadata.countAll());
        assertEquals("DELETE FROM Customer e", metadata.deleteAll());
    }

    @Test
    void nonEntity_failsAtResolutionWithAnActionableMessage() {
        var ex = assertThrows(IllegalArgumentException.class,
                () -> EntityMetadata.from(emf.getMetamodel(), String.class));
        assertTrue(ex.getMessage().contains("java.lang.String is not a JPA entity"), ex.getMessage());
    }

    @Test
    void compositeKey_hasNoSingleIdAttribute() {
        var composite = new EntityMetadata(Object.class, "Thing", null);
        assertThrows(UnsupportedOperationException.class, composite::idAttributeName);
    }
}
