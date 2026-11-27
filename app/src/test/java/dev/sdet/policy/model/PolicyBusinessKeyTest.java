package dev.sdet.policy.model;

import static dev.sdet.policy.support.PolicyFixtures.existingPolicy;
import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Regla 2: qué cuenta como "el mismo titular". */
class PolicyBusinessKeyTest {

    private static Policy withHolder(String name) {
        Policy p = existingPolicy("p1");
        return new Policy(p.policyId(), name, p.type(), p.premium(), p.startDate(), p.endDate(),
                p.status(), p.createdAt(), p.updatedAt());
    }

    @ParameterizedTest(name = "\"{0}\" equivale a \"Ana Gómez\"")
    @ValueSource(strings = {"ana gómez", "ANA GÓMEZ", "  Ana   Gómez  ", "Ana\tGómez"})
    void equivalentHoldersShareKey(String variant) {
        assertThat(withHolder(variant).businessKey()).isEqualTo(withHolder("Ana Gómez").businessKey());
    }

    @Test
    @DisplayName("é compuesta (U+00E9) y é descompuesta (e + U+0301) son el mismo titular")
    void unicodeCompositionIsNormalized() {
        String composed = Normalizer.normalize("José", Normalizer.Form.NFC);
        String decomposed = Normalizer.normalize("José", Normalizer.Form.NFD);
        assertThat(composed).isNotEqualTo(decomposed);

        assertThat(withHolder(decomposed).businessKey()).isEqualTo(withHolder(composed).businessKey());
    }

    @Test
    @DisplayName("las tildes sí distinguen: Gomez y Gómez son titulares distintos")
    void accentsAreSignificant() {
        assertThat(withHolder("Ana Gomez").businessKey()).isNotEqualTo(withHolder("Ana Gómez").businessKey());
    }

    @Test
    void typeAndStartDateArePartOfTheKey() {
        Policy base = existingPolicy("p1");
        Policy otherType = new Policy("p2", base.holderName(), PolicyType.HOME, base.premium(), base.startDate(),
                base.endDate(), base.status(), base.createdAt(), base.updatedAt());
        Policy otherDate = new Policy("p3", base.holderName(), base.type(), base.premium(),
                LocalDate.of(2026, 1, 2), base.endDate(), base.status(), base.createdAt(), base.updatedAt());

        assertThat(otherType.businessKey()).isNotEqualTo(base.businessKey());
        assertThat(otherDate.businessKey()).isNotEqualTo(base.businessKey());
    }

    @Test
    @DisplayName("premium, endDate y status no forman parte de la clave")
    void otherFieldsAreNotPartOfTheKey() {
        Policy base = existingPolicy("p1");
        Policy changed = new Policy("p2", base.holderName(), base.type(), java.math.BigDecimal.ONE, base.startDate(),
                LocalDate.of(2030, 1, 1), PolicyStatus.CANCELLED, base.createdAt(), base.updatedAt());

        assertThat(changed.businessKey()).isEqualTo(base.businessKey());
    }
}
