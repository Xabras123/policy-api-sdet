package dev.sdet.policy.service;

import static dev.sdet.policy.support.PolicyFixtures.CREATED;
import static dev.sdet.policy.support.PolicyFixtures.existingPolicy;
import static dev.sdet.policy.support.PolicyFixtures.validRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.sdet.policy.model.Policy;
import dev.sdet.policy.model.PolicyRequest;
import dev.sdet.policy.model.PolicyStatus;
import dev.sdet.policy.repository.PolicyRepository;
import dev.sdet.policy.validation.PolicyValidator;
import dev.sdet.policy.validation.ValidationException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PolicyServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");

    @Mock
    private PolicyRepository repository;

    private PolicyService service;

    @BeforeEach
    void setUp() {
        service = new PolicyService(repository, new PolicyValidator(),
                Clock.fixed(NOW, ZoneOffset.UTC), () -> "fixed-id");
    }

    @Test
    void createAssignsIdTimestampsAndDefaultStatus() {
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Policy created = service.create(validRequest());

        assertThat(created.policyId()).isEqualTo("fixed-id");
        assertThat(created.status()).isEqualTo(PolicyStatus.ACTIVE);
        assertThat(created.createdAt()).isEqualTo(NOW);
        assertThat(created.updatedAt()).isEqualTo(NOW);
    }

    @Test
    void createNormalizesPremiumToTwoDecimals() {
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        PolicyRequest v = validRequest();

        Policy created = service.create(new PolicyRequest(v.holderName(), v.type(), new java.math.BigDecimal("15"),
                v.startDate(), v.endDate(), null));

        assertThat(created.premium()).hasToString("15.00");
    }

    @Test
    void createTrimsHolderName() {
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        PolicyRequest v = validRequest();

        Policy created = service.create(new PolicyRequest("  Ana  ", v.type(), v.premium(),
                v.startDate(), v.endDate(), null));

        assertThat(created.holderName()).isEqualTo("Ana");
    }

    @Test
    void createDoesNotPersistInvalidRequest() {
        PolicyRequest invalid = new PolicyRequest(null, null, null, null, null, null);

        assertThatThrownBy(() -> service.create(invalid)).isInstanceOf(ValidationException.class);
        verify(repository, never()).save(any());
    }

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
    void updateKeepsCreatedAtAndStatusWhenNotProvided() {
        when(repository.findById("p1")).thenReturn(Optional.of(existingPolicy("p1")));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.update("p1", validRequest());

        ArgumentCaptor<Policy> saved = ArgumentCaptor.forClass(Policy.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().createdAt()).isEqualTo(CREATED);
        assertThat(saved.getValue().updatedAt()).isEqualTo(NOW);
        assertThat(saved.getValue().status()).isEqualTo(PolicyStatus.ACTIVE);
    }

    @Test
    void updateAppliesNewStatus() {
        when(repository.findById("p1")).thenReturn(Optional.of(existingPolicy("p1")));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        PolicyRequest v = validRequest();

        Policy updated = service.update("p1", new PolicyRequest(v.holderName(), v.type(), v.premium(),
                v.startDate(), v.endDate(), PolicyStatus.CANCELLED));

        assertThat(updated.status()).isEqualTo(PolicyStatus.CANCELLED);
    }

    @Test
    void updateThrowsWhenMissing() {
        when(repository.findById("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update("nope", validRequest()))
                .isInstanceOf(PolicyNotFoundException.class);
        verify(repository, never()).save(any());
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
