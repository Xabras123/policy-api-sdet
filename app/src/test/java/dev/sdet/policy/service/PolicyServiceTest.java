package dev.sdet.policy.service;

import static dev.sdet.policy.support.PolicyFixtures.CREATED;
import static dev.sdet.policy.support.PolicyFixtures.existingPolicy;
import static dev.sdet.policy.support.PolicyFixtures.validRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.sdet.policy.error.DuplicatePolicyException;
import dev.sdet.policy.error.PolicyClosedException;
import dev.sdet.policy.model.Policy;
import dev.sdet.policy.model.PolicyRequest;
import dev.sdet.policy.model.PolicyStatus;
import dev.sdet.policy.repository.PolicyRepository;
import dev.sdet.policy.validation.PolicyValidator;
import dev.sdet.policy.validation.ValidationException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PolicyServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);

    @Mock
    private PolicyRepository repository;

    private PolicyService service;

    @BeforeEach
    void setUp() {
        service = new PolicyService(repository, new PolicyValidator(),
                Clock.fixed(NOW, ZoneOffset.UTC), () -> "fixed-id");
    }

    private static PolicyRequest startingOn(LocalDate start) {
        PolicyRequest v = validRequest();
        return new PolicyRequest(v.holderName(), v.type(), v.premium(), start, start.plusYears(1), null);
    }

    @Nested
    @DisplayName("create")
    class Create {

        @Test
        void assignsIdAndTimestampsAndPersists() {
            Policy created = service.create(validRequest());

            assertThat(created.policyId()).isEqualTo("fixed-id");
            assertThat(created.createdAt()).isEqualTo(NOW);
            assertThat(created.updatedAt()).isEqualTo(NOW);
            verify(repository).create(created);
        }

        @Test
        @DisplayName("regla 1: inicio en el pasado => ACTIVE")
        void pastStartIsActive() {
            assertThat(service.create(startingOn(TODAY.minusDays(1))).status()).isEqualTo(PolicyStatus.ACTIVE);
        }

        @Test
        @DisplayName("regla 1: inicio hoy => ACTIVE (límite)")
        void todayStartIsActive() {
            assertThat(service.create(startingOn(TODAY)).status()).isEqualTo(PolicyStatus.ACTIVE);
        }

        @Test
        @DisplayName("regla 1: inicio mañana => PENDING (límite)")
        void tomorrowStartIsPending() {
            assertThat(service.create(startingOn(TODAY.plusDays(1))).status()).isEqualTo(PolicyStatus.PENDING);
        }

        @Test
        @DisplayName("regla 1: 'hoy' es UTC: a las 23:30 en UTC-5 ya es mañana en UTC")
        void todayIsEvaluatedInClockZone() {
            Clock lateUtc = Clock.fixed(Instant.parse("2026-06-02T04:30:00Z"), ZoneOffset.UTC);
            PolicyService utcService = new PolicyService(repository, new PolicyValidator(), lateUtc, () -> "id");

            assertThat(utcService.create(startingOn(LocalDate.of(2026, 6, 2))).status())
                    .isEqualTo(PolicyStatus.ACTIVE);
        }

        @Test
        void rejectsClientStatusWithoutPersisting() {
            PolicyRequest v = validRequest();
            PolicyRequest withStatus = new PolicyRequest(v.holderName(), v.type(), v.premium(),
                    v.startDate(), v.endDate(), PolicyStatus.ACTIVE);

            assertThatThrownBy(() -> service.create(withStatus)).isInstanceOf(ValidationException.class);
            verify(repository, never()).create(any());
        }

        @Test
        void trimsHolderName() {
            PolicyRequest v = validRequest();

            Policy created = service.create(new PolicyRequest("  Ana  ", v.type(), v.premium(),
                    v.startDate(), v.endDate(), null));

            assertThat(created.holderName()).isEqualTo("Ana");
        }

        @Test
        void normalizesPremiumToTwoDecimals() {
            PolicyRequest v = validRequest();

            Policy created = service.create(new PolicyRequest(v.holderName(), v.type(), new BigDecimal("15"),
                    v.startDate(), v.endDate(), null));

            assertThat(created.premium()).hasToString("15.00");
        }

        @Test
        void doesNotPersistInvalidRequest() {
            PolicyRequest invalid = new PolicyRequest(null, null, null, null, null, null);

            assertThatThrownBy(() -> service.create(invalid)).isInstanceOf(ValidationException.class);
            verify(repository, never()).create(any());
        }

        @Test
        @DisplayName("regla 2: propaga el duplicado detectado por el repositorio")
        void propagatesDuplicate() {
            doThrow(new DuplicatePolicyException()).when(repository).create(any());

            assertThatThrownBy(() -> service.create(validRequest())).isInstanceOf(DuplicatePolicyException.class);
        }
    }

    @Nested
    @DisplayName("update")
    class Update {

        @Test
        void keepsCreatedAtAndStatusAndPassesPreviousVersion() {
            Policy existing = existingPolicy("p1");
            when(repository.findById("p1")).thenReturn(Optional.of(existing));

            service.update("p1", validRequest());

            ArgumentCaptor<Policy> saved = ArgumentCaptor.forClass(Policy.class);
            verify(repository).update(org.mockito.ArgumentMatchers.eq(existing), saved.capture());
            assertThat(saved.getValue().createdAt()).isEqualTo(CREATED);
            assertThat(saved.getValue().updatedAt()).isEqualTo(NOW);
            assertThat(saved.getValue().status()).isEqualTo(PolicyStatus.ACTIVE);
        }

        @Test
        void appliesNewStatus() {
            when(repository.findById("p1")).thenReturn(Optional.of(existingPolicy("p1")));
            PolicyRequest v = validRequest();

            Policy updated = service.update("p1", new PolicyRequest(v.holderName(), v.type(), v.premium(),
                    v.startDate(), v.endDate(), PolicyStatus.CANCELLED));

            assertThat(updated.status()).isEqualTo(PolicyStatus.CANCELLED);
        }

        @ParameterizedTest(name = "regla 3: {0} no se puede actualizar")
        @EnumSource(value = PolicyStatus.class, names = {"CANCELLED", "EXPIRED"})
        void closedPolicyCannotBeUpdated(PolicyStatus closed) {
            when(repository.findById("p1")).thenReturn(Optional.of(withStatus(existingPolicy("p1"), closed)));

            assertThatThrownBy(() -> service.update("p1", validRequest()))
                    .isInstanceOf(PolicyClosedException.class)
                    .hasMessageContaining(closed.name());
            verify(repository, never()).update(any(), any());
        }

        @ParameterizedTest(name = "{0} sí se puede actualizar")
        @EnumSource(value = PolicyStatus.class, names = {"PENDING", "ACTIVE"})
        void openPolicyCanBeUpdated(PolicyStatus open) {
            when(repository.findById("p1")).thenReturn(Optional.of(withStatus(existingPolicy("p1"), open)));

            assertThat(service.update("p1", validRequest()).status()).isEqualTo(open);
        }

        @Test
        void throwsWhenMissing() {
            when(repository.findById("nope")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.update("nope", validRequest()))
                    .isInstanceOf(PolicyNotFoundException.class);
            verify(repository, never()).update(any(), any());
        }

        private static Policy withStatus(Policy p, PolicyStatus status) {
            return new Policy(p.policyId(), p.holderName(), p.type(), p.premium(), p.startDate(), p.endDate(),
                    status, p.createdAt(), p.updatedAt());
        }
    }

    @Nested
    @DisplayName("get, list y delete")
    class ReadAndDelete {

        @Test
        void getThrowsWhenMissing() {
            when(repository.findById("nope")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.get("nope"))
                    .isInstanceOf(PolicyNotFoundException.class)
                    .hasMessageContaining("nope");
        }

        @Test
        void listDelegatesToRepository() {
            when(repository.findAll()).thenReturn(List.of(existingPolicy("a"), existingPolicy("b")));

            assertThat(service.list()).extracting(Policy::policyId).containsExactly("a", "b");
        }

        @Test
        void deleteThrowsWhenMissing() {
            when(repository.deleteById("nope")).thenReturn(false);

            assertThatThrownBy(() -> service.delete("nope")).isInstanceOf(PolicyNotFoundException.class);
        }

        @Test
        void deleteSucceedsWhenPresent() {
            when(repository.deleteById("p1")).thenReturn(true);

            service.delete("p1");

            verify(repository).deleteById("p1");
        }
    }
}
