package dev.sdet.policy.service;

import dev.sdet.policy.error.PolicyClosedException;
import dev.sdet.policy.model.Policy;
import dev.sdet.policy.model.PolicyRequest;
import dev.sdet.policy.model.PolicyStatus;
import dev.sdet.policy.repository.PolicyRepository;
import dev.sdet.policy.validation.PolicyValidator;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public class PolicyService {

    private final PolicyRepository repository;
    private final PolicyValidator validator;
    private final Clock clock;
    private final Supplier<String> idGenerator;

    public PolicyService(PolicyRepository repository) {
        this(repository, new PolicyValidator(), Clock.systemUTC(), () -> UUID.randomUUID().toString());
    }

    /** Reloj e IDs inyectables para que las pruebas sean deterministas (incluido "hoy"). */
    public PolicyService(PolicyRepository repository, PolicyValidator validator,
                         Clock clock, Supplier<String> idGenerator) {
        this.repository = repository;
        this.validator = validator;
        this.clock = clock;
        this.idGenerator = idGenerator;
    }

    public Policy create(PolicyRequest request) {
        validator.validateCreate(request);
        Instant now = clock.instant();
        Policy policy = new Policy(idGenerator.get(), request.holderName().strip(), request.type(),
                request.premium(), request.startDate(), request.endDate(),
                initialStatus(request.startDate()), now, now);
        repository.create(policy);
        return policy;
    }

    /** Regla 1: inicio hoy o en el pasado => ACTIVE; inicio futuro => PENDING ("hoy" según el reloj, UTC). */
    private PolicyStatus initialStatus(LocalDate startDate) {
        return startDate.isAfter(LocalDate.now(clock)) ? PolicyStatus.PENDING : PolicyStatus.ACTIVE;
    }

    public Policy get(String policyId) {
        return repository.findById(policyId).orElseThrow(() -> new PolicyNotFoundException(policyId));
    }

    public List<Policy> list() {
        return repository.findAll();
    }

    public Policy update(String policyId, PolicyRequest request) {
        validator.validateUpdate(request);
        Policy existing = get(policyId);
        if (existing.status().isClosed()) {
            throw new PolicyClosedException(policyId, existing.status());
        }
        PolicyStatus status = request.status() == null ? existing.status() : request.status();
        Policy updated = new Policy(policyId, request.holderName().strip(), request.type(),
                request.premium(), request.startDate(), request.endDate(), status,
                existing.createdAt(), clock.instant());
        repository.update(existing, updated);
        return updated;
    }

    public void delete(String policyId) {
        if (!repository.deleteById(policyId)) {
            throw new PolicyNotFoundException(policyId);
        }
    }
}
