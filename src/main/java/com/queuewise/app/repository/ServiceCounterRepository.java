package com.queuewise.app.repository;

import com.queuewise.app.entity.ServiceCounter;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Spring Data JPA repo for ServiceCounter.
 *
 * Method names are translated by Spring into SQL:
 *   findByActiveTrue()       -> SELECT * FROM service_counters WHERE active = true
 *   existsByName(name)       -> SELECT COUNT(*)>0 FROM ... WHERE name = ?
 *   existsByNameAndIdNot(...) -> uniqueness check that excludes the current row
 *                                 (used during update so a record doesn't conflict
 *                                  with its own name).
 */
@Repository
public interface ServiceCounterRepository extends JpaRepository<ServiceCounter, Long> {

    List<ServiceCounter> findByActiveTrue();

    boolean existsByName(String name);

    boolean existsByNameAndIdNot(String name, Long id);
}
