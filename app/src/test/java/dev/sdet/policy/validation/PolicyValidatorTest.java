package dev.sdet.policy.validation;

import static dev.sdet.policy.support.PolicyFixtures.validRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import dev.sdet.policy.model.PolicyRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class PolicyValidatorTest {

    private final PolicyValidator validator = new PolicyValidator();

    @Test
    void acceptsValidRequest() {
        assertThatCode(() -> validator.validateCreate(validRequest())).doesNotThrowAnyException();
    }

    @Test
    void acceptsPremiumWithTrailingZerosBeyondTwoDecimals() {
        PolicyRequest r = validRequest();
        assertThatCode(() -> validator.validateCreate(withPremium(r, new BigDecimal("10.5000"))))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsNullRequest() {
        ValidationException e = catchThrowableOfType(ValidationException.class, () -> validator.validateCreate(null));
        assertThat(e.errors()).containsExactly("body: must not be empty");
    }

    @Test
    @DisplayName("acumula todos los errores en una sola respuesta")
    void collectsAllErrors() {
        PolicyRequest empty = new PolicyRequest(null, null, null, null, null, null);
        ValidationException e = catchThrowableOfType(ValidationException.class, () -> validator.validateCreate(empty));
        assertThat(e.errors()).containsExactlyInAnyOrder(
                "holderName: must not be blank", "type: must not be null", "premium: must not be null",
                "startDate: must not be null", "endDate: must not be null");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRequests")
    void rejectsInvalidField(String expectedError, PolicyRequest request) {
        ValidationException e = catchThrowableOfType(ValidationException.class, () -> validator.validateCreate(request));
        assertThat(e.errors()).containsExactly(expectedError);
    }

    static Stream<Arguments> invalidRequests() {
        PolicyRequest v = validRequest();
        return Stream.of(
                Arguments.of("holderName: must not be blank",
                        new PolicyRequest("   ", v.type(), v.premium(), v.startDate(), v.endDate(), null)),
                Arguments.of("holderName: must be at most 100 characters",
                        new PolicyRequest("x".repeat(101), v.type(), v.premium(), v.startDate(), v.endDate(), null)),
                Arguments.of("premium: must be greater than 0", withPremium(v, BigDecimal.ZERO)),
                Arguments.of("premium: must be greater than 0", withPremium(v, new BigDecimal("-1"))),
                Arguments.of("premium: must have at most 2 decimals", withPremium(v, new BigDecimal("10.123"))),
                Arguments.of("endDate: must be after startDate",
                        new PolicyRequest(v.holderName(), v.type(), v.premium(), v.startDate(), v.startDate(), null)),
                Arguments.of("endDate: must be after startDate",
                        new PolicyRequest(v.holderName(), v.type(), v.premium(), v.startDate(),
                                LocalDate.of(2025, 12, 31), null)));
    }

    @ParameterizedTest(name = "acepta holderName \"{0}\"")
    @MethodSource("validHolderNames")
    void acceptsHolderNameBoundariesAndUnicode(String name) {
        assertThatCode(() -> validator.validateCreate(withHolder(validRequest(), name))).doesNotThrowAnyException();
    }

    static Stream<String> validHolderNames() {
        return Stream.of(
                "A",                       // límite inferior: 1 carácter
                "x".repeat(100),           // límite superior exacto
                "😀".repeat(100),          // 100 code points = 200 chars UTF-16: cuenta como 100
                "José Peña Muñoz",
                "O'Brien",
                "Ana \"La Jefa\" Ruiz",
                "Zoë 🚗🏠",
                "  Ana  ");                // los espacios externos no cuentan
    }

    @Test
    void rejectsHundredAndOneEmojis() {
        ValidationException e = catchThrowableOfType(ValidationException.class,
                () -> validator.validateCreate(withHolder(validRequest(), "😀".repeat(101))));
        assertThat(e.errors()).containsExactly("holderName: must be at most 100 characters");
    }

    @Test
    @DisplayName("regla 1: status prohibido al crear")
    void rejectsStatusOnCreate() {
        PolicyRequest v = validRequest();
        PolicyRequest withStatus = new PolicyRequest(v.holderName(), v.type(), v.premium(), v.startDate(),
                v.endDate(), dev.sdet.policy.model.PolicyStatus.ACTIVE);

        ValidationException e = catchThrowableOfType(ValidationException.class,
                () -> validator.validateCreate(withStatus));

        assertThat(e.errors()).containsExactly(
                "status: must not be provided on create; it is computed by the server");
    }

    @Test
    @DisplayName("en el update, status sí se permite")
    void acceptsStatusOnUpdate() {
        PolicyRequest v = validRequest();
        PolicyRequest withStatus = new PolicyRequest(v.holderName(), v.type(), v.premium(), v.startDate(),
                v.endDate(), dev.sdet.policy.model.PolicyStatus.CANCELLED);

        assertThatCode(() -> validator.validateUpdate(withStatus)).doesNotThrowAnyException();
    }

    private static PolicyRequest withHolder(PolicyRequest v, String name) {
        return new PolicyRequest(name, v.type(), v.premium(), v.startDate(), v.endDate(), v.status());
    }

    private static PolicyRequest withPremium(PolicyRequest v, BigDecimal premium) {
        return new PolicyRequest(v.holderName(), v.type(), premium, v.startDate(), v.endDate(), v.status());
    }
}
