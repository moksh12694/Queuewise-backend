package com.queuewise.app.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * Represents a service counter / queue (e.g., "Dr. Smith - General",
 * "Cash Counter 1", "Loan Desk").
 *
 * Each counter has:
 *  - a token-number prefix (e.g. "A" → tokens "A001", "A002", ...)
 *  - an estimated minutes-per-token used to compute wait times
 *  - an active flag (soft-toggle without deleting)
 *  - a "next token sequence" counter we increment when issuing tokens (Feature 3)
 *
 * @PreUpdate sets updatedAt on every UPDATE; @PrePersist sets createdAt on INSERT.
 */
@Entity
@Table(name = "service_counters")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ServiceCounter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String name;

    @Column(length = 500)
    private String description;

    /** Short prefix used when building token numbers like "A001". */
    @Column(nullable = false, length = 10)
    private String tokenPrefix;

    /** Average time (in minutes) to serve one token at this counter. */
    @Column(nullable = false)
    private Integer avgServiceTimeMinutes;

    /** Soft on/off switch. Inactive counters can't issue new tokens. */
    @Column(nullable = false)
    @Builder.Default
    private Boolean active = true;

    /**
     * Monotonically increasing token sequence for this counter.
     * Feature 3 reads & increments this to form the next token number.
     */
    @Column(nullable = false)
    @Builder.Default
    private Integer nextTokenSequence = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @PrePersist
    public void onCreate() {
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = Instant.now();
    }
}
