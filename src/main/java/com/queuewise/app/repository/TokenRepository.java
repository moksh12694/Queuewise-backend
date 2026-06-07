package com.queuewise.app.repository;

import com.queuewise.app.entity.Token;
import com.queuewise.app.entity.TokenStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repo for Token.
 *
 * @Query lets us write JPQL (an object-oriented SQL-like language operating on
 * entity classes/fields, NOT table/column names). JPQL is portable across
 * databases because Hibernate translates it.
 *
 * Examples of derived queries (auto-translated from method names):
 *   findByUserIdOrderByCreatedAtDesc -> SELECT * FROM tokens WHERE user_id=? ORDER BY created_at DESC
 *   countByServiceCounterIdAndStatus -> SELECT COUNT(*) FROM tokens WHERE counter=? AND status=?
 */
@Repository
public interface TokenRepository extends JpaRepository<Token, Long> {

    List<Token> findByUserIdOrderByCreatedAtDesc(Long userId);

    long countByServiceCounterIdAndStatus(Long counterId, TokenStatus status);

    /**
     * "People ahead" count: tokens at same counter, WAITING, created before me.
     */
    @Query("""
           SELECT COUNT(t)
           FROM Token t
           WHERE t.serviceCounter.id = :counterId
             AND t.status = com.queuewise.app.entity.TokenStatus.WAITING
             AND t.createdAt < :myCreatedAt
           """)
    long countPeopleAhead(@Param("counterId") Long counterId,
                          @Param("myCreatedAt") Instant myCreatedAt);

    /**
     * Find the next token to call: the oldest WAITING token at a counter.
     */
    @Query("""
           SELECT t FROM Token t
           WHERE t.serviceCounter.id = :counterId
             AND t.status = com.queuewise.app.entity.TokenStatus.WAITING
           ORDER BY t.createdAt ASC
           """)
    List<Token> findNextWaiting(@Param("counterId") Long counterId);

    /** The single IN_PROGRESS token at a counter, if any. */
    Optional<Token> findFirstByServiceCounterIdAndStatus(Long counterId, TokenStatus status);

    List<Token> findByServiceCounterIdAndStatusOrderByCreatedAtAsc(Long counterId, TokenStatus status);

    /** Average wait time (called_at - created_at) in seconds for finished tokens. */
    @Query(value = """
           SELECT COALESCE(AVG(EXTRACT(EPOCH FROM (called_at - created_at))), 0)
           FROM tokens
           WHERE service_counter_id = :counterId
             AND called_at IS NOT NULL
           """, nativeQuery = true)
    Double avgWaitSecondsForCounter(@Param("counterId") Long counterId);
}
