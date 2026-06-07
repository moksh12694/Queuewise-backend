package com.queuewise.app.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * One row per queue state transition. Append-only audit trail.
 *
 *  - actor      = the admin (or system) who triggered the change
 *  - eventType  = "GENERATED" | "CALLED" | "COMPLETED" | "CANCELLED" | "SKIPPED"
 *  - fromStatus, toStatus = the token statuses before & after this event
 *
 * QueueLog never gets updated or deleted in normal operation.
 */
@Entity
@Table(name = "queue_logs",
       indexes = {
           @Index(name = "ix_queuelog_counter_time", columnList = "service_counter_id,event_time"),
           @Index(name = "ix_queuelog_token", columnList = "token_id")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class QueueLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "token_id", nullable = false)
    private Token token;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_counter_id", nullable = false)
    private ServiceCounter serviceCounter;

    /** Null when the actor is the system (e.g., auto-generated). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_user_id")
    private User actor;

    @Column(name = "event_type", nullable = false, length = 30)
    private String eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 20)
    private TokenStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 20)
    private TokenStatus toStatus;

    @Column(name = "event_time", nullable = false, updatable = false)
    private Instant eventTime;

    @PrePersist
    public void onCreate() {
        this.eventTime = Instant.now();
    }
}
