package io.lumen.data.repository;

import io.lumen.data.pageable.Page;
import io.lumen.data.pageable.Pageable;

import java.util.List;

public interface RenamedEntityRepository extends JpaRepository<RenamedEntity, Long> {
    List<RenamedEntity> findByName(String name);
    long countByAgeGreaterThan(int age);
    boolean existsByName(String name);
    long deleteByName(String name);
    Page<RenamedEntity> findByAgeGreaterThan(int age, Pageable pageable);
}
