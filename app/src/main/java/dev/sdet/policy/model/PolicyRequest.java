package dev.sdet.policy.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Payload de entrada para crear (status opcional, por defecto ACTIVE) o reemplazar una póliza. */
public record PolicyRequest(
        String holderName,
        PolicyType type,
        BigDecimal premium,
        LocalDate startDate,
        LocalDate endDate,
        PolicyStatus status) {
}
