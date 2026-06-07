package com.queuewise.app.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * JPA Entity representing an application user.
 *
 * Annotations:
 *  @Entity              - tells Hibernate this class maps to a database table.
 *  @Table(name=...)     - explicit table name. "user" is a reserved keyword in
 *                         PostgreSQL, so we call our table "users".
 *  @Id                  - marks the primary key column.
 *  @GeneratedValue      - tells the DB to auto-generate the id (auto-increment).
 *  @Column              - lets us customize the column (nullable, unique, length).
 *  @Enumerated(STRING)  - store the enum's name ("USER"/"ADMIN") not its ordinal.
 *
 * Lombok:
 *  @Getter @Setter      - generates getters and setters for every field.
 *  @NoArgsConstructor   - JPA requires an empty constructor to instantiate entities.
 *  @AllArgsConstructor  - convenient for tests / builder usage.
 *  @Builder             - generates a fluent builder: User.builder().email("...").build()
 */
@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, unique = true, length = 150)
    private String email;

    /** BCrypt-hashed password. We NEVER store plain text. */
    @Column(nullable = false)
    private String password;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * @PrePersist runs once, just before this entity is inserted for the first time.
     * Perfect place to set createdAt without relying on the caller.
     */
    @PrePersist
    public void onCreate() {
        this.createdAt = Instant.now();
    }
}
