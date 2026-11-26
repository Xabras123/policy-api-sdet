package dev.sdet.policy.repository;

import dev.sdet.policy.model.Policy;
import java.util.List;
import java.util.Optional;

/** Puerto de persistencia: el service no conoce DynamoDB, así se prueba sin AWS. */
public interface PolicyRepository {
    Policy save(Policy policy);

    Optional<Policy> findById(String policyId);

    List<Policy> findAll();

    boolean deleteById(String policyId);
}
