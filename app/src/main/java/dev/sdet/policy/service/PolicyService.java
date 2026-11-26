package dev.sdet.policy.service;

import dev.sdet.policy.model.Policy;
import dev.sdet.policy.model.PolicyRequest;
import dev.sdet.policy.model.PolicyStatus;
import dev.sdet.policy.repository.PolicyRepository;
import dev.sdet.policy.validation.PolicyValidator;
import java.time.Clock;
import java.time.Instant;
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

    /** Reloj e IDs inyectables para que las pruebas sean deterministas. */
    public PolicyService(PolicyRepository repository, PolicyValidator validator,
                         Clock clock, Supplier<String> idGenerator) {
        this.repository = repository;
        this.validator = validator;
        this.clock = clock;
        this.idGenerator = idGenerator;
    }

    public Policy create(PolicyRequest request) {
        validator.validate(request);
        Instant now = clock.instant();
        PolicyStatus status = request.status() == null ? PolicyStatus.ACTIVE : request.status();
        return repository.save(new Policy(idGenerator.get(), request.holderName().strip(), request.type(),
                request.premium(), request.startDate(), request.endDate(), status, now, now));
    }

    public Policy get(String policyId) {
        return repository.findById(policyId).orElseThrow(() -> new PolicyNotFoundException(policyId));
    }

    public List<Policy> list() {
        return repository.findAll();
    }

    public Policy update(String policyId, PolicyRequest request) {
        validator.validate(request);
        Policy existing = get(policyId);
        PolicyStatus status = request.status() == null ? existing.status() : request.status();
        return repository.save(new Policy(policyId, request.holderName().strip(), request.type(),
                request.premium(), request.startDate(), request.endDate(), status,
                existing.createdAt(), clock.instant()));
    }

    public void delete(String policyId) {
        if (!repository.deleteById(policyId)) {
            throw new PolicyNotFoundException(policyId);
        }
    }
}
