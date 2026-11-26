package dev.sdet.policy.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record Policy(
        String policyId,
        String holderName,
        PolicyType type,
        BigDecimal premium,
        LocalDate startDate,
        LocalDate endDate,
        PolicyStatus status,
        Instant createdAt,
        Instant updatedAt) {
}
