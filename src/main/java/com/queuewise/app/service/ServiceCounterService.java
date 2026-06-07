package com.queuewise.app.service;

import com.queuewise.app.dto.ServiceCounterRequest;
import com.queuewise.app.dto.ServiceCounterResponse;
import com.queuewise.app.entity.ServiceCounter;
import com.queuewise.app.exception.BadRequestException;
import com.queuewise.app.exception.ResourceNotFoundException;
import com.queuewise.app.repository.ServiceCounterRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Business logic for service counters.
 *
 * Why a separate service class?
 *   - Controllers should not know about JPA or business rules.
 *   - Easy to unit-test by mocking the repository.
 *   - Multiple controllers / schedulers could reuse the same operations.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ServiceCounterService {

    private final ServiceCounterRepository repository;

    // ------------ CREATE ------------

    @Transactional
    public ServiceCounterResponse create(ServiceCounterRequest req) {
        if (repository.existsByName(req.getName())) {
            throw new BadRequestException("A counter with this name already exists");
        }

        ServiceCounter counter = ServiceCounter.builder()
                .name(req.getName())
                .description(req.getDescription())
                .tokenPrefix(req.getTokenPrefix())
                .avgServiceTimeMinutes(req.getAvgServiceTimeMinutes())
                .active(true)
                .nextTokenSequence(1)
                .build();

        ServiceCounter saved = repository.save(counter);
        log.info("Created service counter id={} name={}", saved.getId(), saved.getName());
        return toResponse(saved);
    }

    // ------------ READ ------------

    /** Public list — only active counters (what customers can pick from). */
    public List<ServiceCounterResponse> listActive() {
        return repository.findByActiveTrue().stream()
                .map(this::toResponse)
                .toList();
    }

    /** Admin list — every counter including inactive. */
    public List<ServiceCounterResponse> listAll() {
        return repository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    public ServiceCounterResponse getById(Long id) {
        return toResponse(findOrThrow(id));
    }

    // ------------ UPDATE ------------

    @Transactional
    public ServiceCounterResponse update(Long id, ServiceCounterRequest req) {
        ServiceCounter counter = findOrThrow(id);

        // Name uniqueness, excluding self
        if (repository.existsByNameAndIdNot(req.getName(), id)) {
            throw new BadRequestException("Another counter with this name already exists");
        }

        counter.setName(req.getName());
        counter.setDescription(req.getDescription());
        counter.setTokenPrefix(req.getTokenPrefix());
        counter.setAvgServiceTimeMinutes(req.getAvgServiceTimeMinutes());

        // Hibernate's "dirty checking" detects the field changes and emits UPDATE
        // when the @Transactional method returns. No explicit save() needed,
        // but calling save() is also valid and a touch more explicit.
        ServiceCounter updated = repository.save(counter);
        log.info("Updated service counter id={}", updated.getId());
        return toResponse(updated);
    }

    @Transactional
    public ServiceCounterResponse activate(Long id) {
        ServiceCounter counter = findOrThrow(id);
        counter.setActive(true);
        return toResponse(repository.save(counter));
    }

    @Transactional
    public ServiceCounterResponse deactivate(Long id) {
        ServiceCounter counter = findOrThrow(id);
        counter.setActive(false);
        return toResponse(repository.save(counter));
    }

    // ------------ HELPERS ------------

    /**
     * Package-private so other services (Feature 3 Token service) can fetch the
     * full entity by id with a consistent not-found error.
     */
    ServiceCounter findOrThrow(Long id) {
        return repository.findById(id).orElseThrow(() ->
                new ResourceNotFoundException("Service counter not found with id " + id));
    }

    private ServiceCounterResponse toResponse(ServiceCounter c) {
        return ServiceCounterResponse.builder()
                .id(c.getId())
                .name(c.getName())
                .description(c.getDescription())
                .tokenPrefix(c.getTokenPrefix())
                .avgServiceTimeMinutes(c.getAvgServiceTimeMinutes())
                .active(c.getActive())
                .createdAt(c.getCreatedAt())
                .updatedAt(c.getUpdatedAt())
                .build();
    }
}
