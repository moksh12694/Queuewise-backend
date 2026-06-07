package com.queuewise.app.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * A single token in a queue.
 *
 * Relationships:
 *  @ManyToOne(User)            - many tokens can belong to the same user
 *  @ManyToOne(ServiceCounter)  - many tokens belong to the same counter
 *  fetch = LAZY                - don't load the related entity until accessed
 *                                (avoids huge SELECTs when listing tokens).
 *  @JoinColumn                 - the actual foreign-key column in the tokens table.
 *
 * @UniqueConstraint on (service_counter_id, token_number) guarantees no two
 * tokens at the same counter share a number — a safety net against race conditions.
 */
@Entity
@Table(
    name = "tokens",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_counter_tokennum",
        columnNames = {"service_counter_id", "token_number"}
    ),
    indexes = {
        @Index(name = "ix_tokens_counter_status", columnList = "service_counter_id,status"),
        @Index(name = "ix_tokens_user", columnList = "user_id")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Token {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Human-friendly identifier: "A001", "A002", "DR1-007" */
    @Column(name = "token_number", nullable = false, length = 20)
    private String tokenNumber;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_counter_id", nullable = false)
    private ServiceCounter serviceCounter;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TokenStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Set when status transitions to IN_PROGRESS */
    @Column(name = "called_at")
    private Instant calledAt;

    /** Set when status transitions to COMPLETED / CANCELLED / SKIPPED */
    @Column(name = "finished_at")
    private Instant finishedAt;

    @PrePersist
    public void onCreate() {
        this.createdAt = Instant.now();
        if (this.status == null) this.status = TokenStatus.WAITING;
    }
}
