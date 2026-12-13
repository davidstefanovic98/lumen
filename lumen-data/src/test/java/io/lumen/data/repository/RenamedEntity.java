package io.lumen.data.repository;

import jakarta.persistence.*;

/**
 * An entity whose JPA entity name ("Customer") differs from its class name. JPQL refers to
 * entities by that name, so every generated query must use it, never the class's simple name.
 */
@Entity(name = "Customer")
@Table(name = "customer")
public class RenamedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long customerId;   // deliberately not named "id"

    private String name;
    private int age;

    public RenamedEntity() {}

    public RenamedEntity(String name, int age) {
        this.name = name;
        this.age = age;
    }

    public Long getCustomerId() { return customerId; }
    public String getName()     { return name; }
    public int getAge()         { return age; }
}
