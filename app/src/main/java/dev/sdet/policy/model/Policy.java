package dev.sdet.policy.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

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

    /**
     * Regla 2: identidad de negocio (titular + tipo + fecha de inicio). El titular se normaliza
     * (Unicode NFC, espacios colapsados, minúsculas) para que "Ana  GÓMEZ" y "ana gómez" choquen.
     */
    public String businessKey() {
        return normalizeHolder(holderName) + "#" + type + "#" + startDate;
    }

    static String normalizeHolder(String name) {
        return Normalizer.normalize(name.strip(), Normalizer.Form.NFC)
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }
}
