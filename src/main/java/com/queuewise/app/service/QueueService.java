package com.queuewise.app.service;

import com.queuewise.app.dto.TokenResponse;
import com.queuewise.app.entity.QueueLog;
import com.queuewise.app.entity.ServiceCounter;
import com.queuewise.app.entity.Token;
import com.queuewise.app.entity.TokenStatus;
import com.queuewise.app.entity.User;
import com.queuewise.app.exception.BadRequestException;
import com.queuewise.app.exception.ResourceNotFoundException;
import com.queuewise.app.repository.QueueLogRepository;
import com.queuewise.app.repository.ServiceCounterRepository;
import com.queuewise.app.repository.TokenRepository;
import com.queuewise.app.security.AuthenticatedUserProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Admin-facing operations that move the queue forward.
 *
 * State-machine rules enforced here:
 *   - "call next": fails if a token is already IN_PROGRESS at that counter,
 *                  or if no WAITING tokens exist
 *   - "complete":  fails unless there's an IN_PROGRESS token
 *   - "skip":      fails unless there's an IN_PROGRESS token
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class QueueService {

    private final TokenRepository tokenRepository;
    private final ServiceCounterRepository counterRepository;
    private final QueueLogRepository queueLogRepository;
    private final TokenService tokenService;
    private final AuthenticatedUserProvider currentUser;

    // ===========================================================
    //  CALL NEXT
    // ===========================================================
    @Transactional
    public TokenResponse callNext(Long counterId) {
        ServiceCounter counter = loadCounter(counterId);

        // Make sure no token is currently in progress at this counter
        tokenRepository.findFirstByServiceCounterIdAndStatus(counterId, TokenStatus.IN_PROGRESS)
                .ifPresent(t -> {
                    throw new BadRequestException(
                            "Token " + t.getTokenNumber() + " is already in progress. " +
                            "Complete or skip it before calling next.");
                });

        Token next = tokenRepository.findNextWaiting(counterId).stream()
                .findFirst()
                .orElseThrow(() -> new BadRequestException("No waiting tokens at this counter"));

        TokenStatus from = next.getStatus();
        next.setStatus(TokenStatus.IN_PROGRESS);
        next.setCalledAt(Instant.now());

        log(next, counter, from, TokenStatus.IN_PROGRESS, "CALLED");
        log.info("Called token {} at counter {}", next.getTokenNumber(), counter.getName());
        return tokenService.toResponse(next);
    }

    // ===========================================================
    //  COMPLETE
    // ===========================================================
    @Transactional
    public TokenResponse complete(Long counterId) {
        ServiceCounter counter = loadCounter(counterId);
        Token current = currentInProgress(counterId);

        TokenStatus from = current.getStatus();
        current.setStatus(TokenStatus.COMPLETED);
        current.setFinishedAt(Instant.now());

        log(current, counter, from, TokenStatus.COMPLETED, "COMPLETED");
        log.info("Completed token {} at counter {}", current.getTokenNumber(), counter.getName());
        return tokenService.toResponse(current);
    }

    // ===========================================================
    //  SKIP
    // ===========================================================
    @Transactional
    public TokenResponse skip(Long counterId) {
        ServiceCounter counter = loadCounter(counterId);
        Token current = currentInProgress(counterId);

        TokenStatus from = current.getStatus();
        current.setStatus(TokenStatus.SKIPPED);
        current.setFinishedAt(Instant.now());

        log(current, counter, from, TokenStatus.SKIPPED, "SKIPPED");
        log.info("Skipped token {} at counter {}", current.getTokenNumber(), counter.getName());
        return tokenService.toResponse(current);
    }

    // ===========================================================
    //  HELPERS
    // ===========================================================

    private ServiceCounter loadCounter(Long id) {
        return counterRepository.findById(id).orElseThrow(() ->
                new ResourceNotFoundException("Service counter not found with id " + id));
    }

    private Token currentInProgress(Long counterId) {
        return tokenRepository
                .findFirstByServiceCounterIdAndStatus(counterId, TokenStatus.IN_PROGRESS)
                .orElseThrow(() -> new BadRequestException(
                        "No token is currently in progress at this counter"));
    }

    private void log(Token token, ServiceCounter counter,
                     TokenStatus from, TokenStatus to, String eventType) {
        User actor = null;
        try {
            actor = currentUser.getCurrentUser();
        } catch (Exception ignored) {
            // system-triggered events have no actor
        }
        QueueLog entry = QueueLog.builder()
                .token(token)
                .serviceCounter(counter)
                .actor(actor)
                .fromStatus(from)
                .toStatus(to)
                .eventType(eventType)
                .build();
        queueLogRepository.save(entry);
    }
}
