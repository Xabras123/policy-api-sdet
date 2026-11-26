package dev.sdet.policy.support;

import dev.sdet.policy.model.Policy;
import dev.sdet.policy.model.PolicyRequest;
import dev.sdet.policy.model.PolicyStatus;
import dev.sdet.policy.model.PolicyType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class PolicyFixtures {
    public static final Instant CREATED = Instant.parse("2026-01-01T10:00:00Z");

    private PolicyFixtures() {
    }

    public static PolicyRequest validRequest() {
        return new PolicyRequest("Ana Gómez", PolicyType.AUTO, new BigDecimal("1200.50"),
                LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), null);
    }

    public static Policy existingPolicy(String id) {
        return new Policy(id, "Ana Gómez", PolicyType.AUTO, new BigDecimal("1200.50"),
                LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), PolicyStatus.ACTIVE, CREATED, CREATED);
    }
}
