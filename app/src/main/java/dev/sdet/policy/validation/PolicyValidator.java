package dev.sdet.policy.validation;

import dev.sdet.policy.model.Policy;
import dev.sdet.policy.model.PolicyRequest;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Reglas de negocio del payload; acumula todos los errores en vez de fallar en el primero. */
public class PolicyValidator {

    static final int HOLDER_NAME_MAX = 100;
    static final int PREMIUM_MAX_SCALE = Policy.PREMIUM_SCALE;

    public void validate(PolicyRequest request) {
        List<String> errors = new ArrayList<>();
        if (request == null) {
            throw new ValidationException(List.of("body: must not be empty"));
        }
        if (request.holderName() == null || request.holderName().isBlank()) {
            errors.add("holderName: must not be blank");
        } else if (request.holderName().length() > HOLDER_NAME_MAX) {
            errors.add("holderName: must be at most " + HOLDER_NAME_MAX + " characters");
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
        if (!errors.isEmpty()) {
            throw new ValidationException(errors);
        }
    }
}
