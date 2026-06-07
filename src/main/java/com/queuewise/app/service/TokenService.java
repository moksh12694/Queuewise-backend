package com.queuewise.app.service;

import com.queuewise.app.dto.TokenGenerateRequest;
import com.queuewise.app.dto.TokenResponse;
import com.queuewise.app.entity.ServiceCounter;
import com.queuewise.app.entity.Token;
import com.queuewise.app.entity.TokenStatus;
import com.queuewise.app.entity.User;
import com.queuewise.app.exception.BadRequestException;
import com.queuewise.app.exception.ResourceNotFoundException;
import com.queuewise.app.repository.ServiceCounterRepository;
import com.queuewise.app.repository.TokenRepository;
import com.queuewise.app.security.AuthenticatedUserProvider;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Token (queue position) operations.
 *
 * Concurrency:
 *   When two users try to generate a token for the same counter at the same time,
 *   they would both read the same nextTokenSequence. To prevent that we acquire a
 *   PESSIMISTIC_WRITE row-lock on the ServiceCounter row inside generate().
 *   This serializes token issuance for that counter until the transaction commits.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TokenService {

    private final TokenRepository tokenRepository;
    private final ServiceCounterRepository counterRepository;
    private final AuthenticatedUserProvider currentUser;
    private final EntityManager entityManager;

    // ===========================================================
    //  GENERATE TOKEN
    // ===========================================================
    @Transactional
    public TokenResponse generate(TokenGenerateRequest req) {
        User user = currentUser.getCurrentUser();

        // Pessimistic lock on the counter row → exclusive write access until commit
        ServiceCounter counter = entityManager.find(
                ServiceCounter.class,
                req.getServiceCounterId(),
                LockModeType.PESSIMISTIC_WRITE);

        if (counter == null) {
            throw new ResourceNotFoundException(
                    "Service counter not found with id " + req.getServiceCounterId());
        }
        if (Boolean.FALSE.equals(counter.getActive())) {
            throw new BadRequestException("This counter is not accepting tokens right now");
        }

        // Build the token number (e.g. "A007") and increment the sequence
        int sequence = counter.getNextTokenSequence();
        String tokenNumber = counter.getTokenPrefix() + String.format("%03d", sequence);
        counter.setNextTokenSequence(sequence + 1);

        Token token = Token.builder()
                .tokenNumber(tokenNumber)
                .user(user)
                .serviceCounter(counter)
                .status(TokenStatus.WAITING)
                .build();

        Token saved = tokenRepository.save(token);
        log.info("Issued token {} to user {} at counter {}",
                tokenNumber, user.getEmail(), counter.getName());

        return toResponse(saved);
    }

    // ===========================================================
    //  READ
    // ===========================================================

    /** Get one token by id with current "people ahead" + ETA. */
    public TokenResponse getById(Long id) {
        return toResponse(findOrThrow(id));
    }

    /** List the current user's own tokens (newest first). */
    public List<TokenResponse> getMyTokens() {
        User user = currentUser.getCurrentUser();
        return tokenRepository.findByUserIdOrderByCreatedAtDesc(user.getId()).stream()
                .map(this::toResponse)
                .toList();
    }

    /** Admin: list all WAITING tokens at a counter (the live queue). */
    public List<TokenResponse> getQueueAt(Long counterId) {
        // ensure counter exists
        counterRepository.findById(counterId).orElseThrow(() ->
                new ResourceNotFoundException("Service counter not found with id " + counterId));
        return tokenRepository
                .findByServiceCounterIdAndStatusOrderByCreatedAtAsc(counterId, TokenStatus.WAITING)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    // ===========================================================
    //  CANCEL (user)
    // ===========================================================
    @Transactional
    public TokenResponse cancel(Long tokenId) {
        Token token = findOrThrow(tokenId);
        User user = currentUser.getCurrentUser();

        // A user may only cancel their own token. Admins may cancel any.
        boolean owner = token.getUser().getId().equals(user.getId());
        boolean admin = user.getRole().name().equals("ADMIN");
        if (!owner && !admin) {
            throw new BadRequestException("You can only cancel your own token");
        }

        if (token.getStatus() != TokenStatus.WAITING) {
            throw new BadRequestException(
                    "Only WAITING tokens can be cancelled. Current status: " + token.getStatus());
        }

        token.setStatus(TokenStatus.CANCELLED);
        token.setFinishedAt(java.time.Instant.now());
        log.info("Cancelled token id={} number={}", token.getId(), token.getTokenNumber());
        return toResponse(token);
    }

    // ===========================================================
    //  Helpers used by this and other services
    // ===========================================================

    Token findOrThrow(Long id) {
        return tokenRepository.findById(id).orElseThrow(() ->
                new ResourceNotFoundException("Token not found with id " + id));
    }

    /**
     * Build the response, computing derived fields.
     * Made public so QueueService (Feature 4) can reuse it.
     */
    public TokenResponse toResponse(Token t) {
        ServiceCounter counter = t.getServiceCounter();

        long peopleAhead = 0;
        long etaMinutes = 0;
        if (t.getStatus() == TokenStatus.WAITING) {
            peopleAhead = tokenRepository.countPeopleAhead(counter.getId(), t.getCreatedAt());
            etaMinutes = peopleAhead * counter.getAvgServiceTimeMinutes();
        }

        return TokenResponse.builder()
                .id(t.getId())
                .tokenNumber(t.getTokenNumber())
                .status(t.getStatus())
                .serviceCounterId(counter.getId())
                .serviceCounterName(counter.getName())
                .userId(t.getUser().getId())
                .userName(t.getUser().getName())
                .createdAt(t.getCreatedAt())
                .calledAt(t.getCalledAt())
                .finishedAt(t.getFinishedAt())
                .peopleAhead(peopleAhead)
                .estimatedWaitMinutes(etaMinutes)
                .build();
    }
}
