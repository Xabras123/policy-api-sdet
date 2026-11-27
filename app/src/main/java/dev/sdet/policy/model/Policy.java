package dev.sdet.policy.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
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

    /** Moneda con 2 decimales siempre: DynamoDB descarta ceros finales (1200.50 -> 1200.5). */
    public static final int PREMIUM_SCALE = 2;

    public Policy {
        if (premium != null) {
            premium = premium.setScale(PREMIUM_SCALE, RoundingMode.UNNECESSARY);
        }
    }
}
