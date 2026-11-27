package dev.sdet.policy.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Payload de entrada. {@code status} está prohibido al crear (lo calcula el servidor)
 * y es opcional al reemplazar (si falta, se conserva el actual).
 */
public record PolicyRequest(
        String holderName,
        PolicyType type,
        BigDecimal premium,
        LocalDate startDate,
        LocalDate endDate,
        PolicyStatus status) {
}
