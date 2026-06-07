package com.queuewise.app.repository;

import com.queuewise.app.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Spring Data JPA repository for User.
 *
 * By extending JpaRepository<User, Long> we automatically get:
 *   save(user), findById(id), findAll(), deleteById(id), count(), existsById(id), ...
 *
 * Spring inspects custom method names like "findByEmail" and writes the SQL for us:
 *   "SELECT u FROM User u WHERE u.email = :email"
 *
 * Optional<T> is Java's way of saying "this might return nothing" without using null.
 */
@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);
}
