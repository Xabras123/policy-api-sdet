package dev.sdet.policy.validation;

import dev.sdet.policy.model.Policy;
import dev.sdet.policy.model.PolicyRequest;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Reglas del payload; acumula todos los errores en vez de fallar en el primero. */
public class PolicyValidator {

    static final int HOLDER_NAME_MAX = 100;
    static final int PREMIUM_MAX_SCALE = Policy.PREMIUM_SCALE;

    /** Regla 1: al crear, el estado lo calcula el servidor; enviarlo es un error. */
    public void validateCreate(PolicyRequest request) {
        List<String> errors = commonErrors(request);
        if (request.status() != null) {
            errors.add("status: must not be provided on create; it is computed by the server");
        }
        throwIfAny(errors);
    }

    /** En el PUT sí se acepta status (p. ej. para cancelar una póliza). */
    public void validateUpdate(PolicyRequest request) {
        throwIfAny(commonErrors(request));
    }

    private List<String> commonErrors(PolicyRequest request) {
        if (request == null) {
            throw new ValidationException(List.of("body: must not be empty"));
        }
        List<String> errors = new ArrayList<>();
        String holder = request.holderName();
        if (holder == null || holder.isBlank()) {
            errors.add("holderName: must not be blank");
        } else {
            String stripped = holder.strip();
            // Se cuentan code points, no chars UTF-16: un emoji cuenta como 1 carácter, no 2
            if (stripped.codePointCount(0, stripped.length()) > HOLDER_NAME_MAX) {
                errors.add("holderName: must be at most " + HOLDER_NAME_MAX + " characters");
            }
        }
        if (request.type() == null) {
            errors.add("type: must not be null");
        }
        if (request.premium() == null) {
            errors.add("premium: must not be null");
        } else {
            if (request.premium().compareTo(BigDecimal.ZERO) <= 0) {
                errors.add("premium: must be greater than 0");
            }
            if (request.premium().stripTrailingZeros().scale() > PREMIUM_MAX_SCALE) {
                errors.add("premium: must have at most " + PREMIUM_MAX_SCALE + " decimals");
            }
        }
        if (request.startDate() == null) {
            errors.add("startDate: must not be null");
        }
        if (request.endDate() == null) {
            errors.add("endDate: must not be null");
        }
        if (request.startDate() != null && request.endDate() != null
                && !request.endDate().isAfter(request.startDate())) {
            errors.add("endDate: must be after startDate");
        }
        return errors;
    }

    private static void throwIfAny(List<String> errors) {
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
    }
}
