package io.lumen.data.query;

import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.Metamodel;

/**
 * What the repository layer needs to know about the entity a repository manages, resolved once
 * from the JPA metamodel when the repository is created, plus the JPQL fragments built from it.
 *
 * <p>JPQL refers to an entity by its <em>entity name</em> - {@code @Entity(name = "Customer")},
 * defaulting to the unqualified class name - never by its Java class name. Every generated query
 * used to be hand-built as {@code "... FROM " + entityClass.getSimpleName() + " e"} (about eight
 * copies across the executors and {@link NameResolvingQueryParser}), so any entity with an
 * explicit name failed every built-in and derived query with "Could not resolve root entity".
 * The metamodel is the authority on the name (it also reflects {@code orm.xml} overrides), so it
 * is read from there rather than from the {@code @Entity} annotation.
 *
 * @param javaType        the entity class
 * @param entityName      the JPA entity name, as JPQL must spell it
 * @param idAttributeName the identifier attribute's name, or {@code null} for an
 *                        {@code @IdClass} composite key (no single attribute to name)
 */
public record EntityMetadata(Class<?> javaType, String entityName, String idAttributeName) {

    /**
     * The alias every generated query binds the entity to ({@code SELECT e FROM Customer e}).
     * Clauses appended to a generated query ({@code ORDER BY e.name}, {@code WHERE e.age > ?1})
     * must use the same one.
     */
    public static final String ALIAS = "e";

    /**
     * @throws IllegalArgumentException if {@code entityClass} isn't an entity of this
     *         persistence unit (e.g. missing {@code @Entity}, or not listed/scanned)
     */
    public static EntityMetadata from(Metamodel metamodel, Class<?> entityClass) {
        EntityType<?> type;
        try {
            type = metamodel.entity(entityClass);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(entityClass.getName() + " is not a JPA entity of this "
                    + "persistence unit - is it annotated with @Entity and included in the unit?", e);
        }
        String idAttribute = type.hasSingleIdAttribute()
                ? type.getId(type.getIdType().getJavaType()).getName()
                : null;
        return new EntityMetadata(entityClass, type.getName(), idAttribute);
    }

    /** The identifier attribute's name; fails clearly for a composite ({@code @IdClass}) key. */
    @Override
    public String idAttributeName() {
        if (idAttributeName == null) {
            throw new UnsupportedOperationException(entityName + " has a composite (@IdClass) key, "
                    + "which has no single identifier attribute to query by");
        }
        return idAttributeName;
    }

    /** {@code SELECT e FROM <entity> e} */
    public String selectAll() {
        return "SELECT " + ALIAS + " FROM " + entityName + " " + ALIAS;
    }

    /** {@code SELECT COUNT(e) FROM <entity> e} */
    public String countAll() {
        return "SELECT COUNT(" + ALIAS + ") FROM " + entityName + " " + ALIAS;
    }

    /** {@code DELETE FROM <entity> e} */
    public String deleteAll() {
        return "DELETE FROM " + entityName + " " + ALIAS;
    }
}
