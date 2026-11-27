package dev.sdet.policy.repository;

import static dev.sdet.policy.support.PolicyFixtures.existingPolicy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sdet.policy.error.ConcurrentUpdateException;
import dev.sdet.policy.error.DuplicatePolicyException;
import dev.sdet.policy.model.Policy;
import dev.sdet.policy.model.PolicyStatus;
import dev.sdet.policy.model.PolicyType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.containers.localstack.LocalStackContainer.Service;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.model.ScanEnhancedRequest;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

/** Integración real contra DynamoDB de LocalStack: mapeo de tipos, transacciones y paginación. */
@Testcontainers
class DynamoPolicyRepositoryIT {

    @Container
    static final LocalStackContainer LOCALSTACK = new LocalStackContainer(
            DockerImageName.parse(System.getProperty("localstack.image", "localstack/localstack:4.0.3")))
            .withServices(Service.DYNAMODB);

    private static DynamoDbEnhancedClient enhanced;
    private String policiesTable;
    private String keysTable;
    private DynamoPolicyRepository repository;

    @BeforeAll
    static void createClient() {
        DynamoDbClient client = DynamoDbClient.builder()
                .endpointOverride(LOCALSTACK.getEndpoint())
                .region(Region.of(LOCALSTACK.getRegion()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(LOCALSTACK.getAccessKey(), LOCALSTACK.getSecretKey())))
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .build();
        enhanced = DynamoDbEnhancedClient.builder().dynamoDbClient(client).build();
    }

    /** Tablas nuevas por prueba: aislamiento total, sin depender del orden de ejecución. */
    @BeforeEach
    void createTables() {
        String suffix = UUID.randomUUID().toString();
        policiesTable = "policies-" + suffix;
        keysTable = "keys-" + suffix;
        enhanced.table(policiesTable, DynamoPolicyRepository.POLICY_SCHEMA).createTable();
        enhanced.table(keysTable, DynamoPolicyRepository.KEY_SCHEMA).createTable();
        repository = repositoryWithPageSize(DynamoPolicyRepository.DEFAULT_SCAN_PAGE_SIZE);
    }

    private DynamoPolicyRepository repositoryWithPageSize(int pageSize) {
        return new DynamoPolicyRepository(enhanced, policiesTable, keysTable, pageSize);
    }

    private static Policy policy(String id, String holder, PolicyType type, LocalDate start) {
        Policy base = existingPolicy(id);
        return new Policy(id, holder, type, base.premium(), start, start.plusYears(1), PolicyStatus.ACTIVE,
                base.createdAt(), base.updatedAt());
    }

    private static Policy touched(Policy p, String holder, PolicyStatus status) {
        return new Policy(p.policyId(), holder, p.type(), p.premium(), p.startDate(), p.endDate(), status,
                p.createdAt(), p.updatedAt().plusSeconds(60));
    }

    private long keyCount() {
        return enhanced.table(keysTable, DynamoPolicyRepository.KEY_SCHEMA).scan().items().stream().count();
    }

    @Nested
    @DisplayName("mapeo y CRUD básico")
    class Mapping {

        @Test
        void savesAndReadsBackAllFieldsWithoutPrecisionLoss() {
            Policy original = new Policy("p1", "Ana Gómez", PolicyType.LIFE, new BigDecimal("1200.55"),
                    LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), PolicyStatus.PENDING,
                    Instant.parse("2026-01-01T10:00:00.123Z"), Instant.parse("2026-02-01T10:00:00Z"));

            repository.create(original);

            assertThat(repository.findById("p1")).contains(original);
        }

        /** Regresión: DynamoDB devuelve 1200.5; el contrato de la API exige 1200.50. */
        @Test
        void premiumKeepsTwoDecimalsAfterRoundTrip() {
            repository.create(existingPolicy("p1"));

            assertThat(repository.findById("p1")).get()
                    .extracting(p -> p.premium().toPlainString()).isEqualTo("1200.50");
        }

        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {"José Peña Muñoz", "O'Brien", "Ana \"La Jefa\" Ruiz", "Zoë 😀🚗", "北京 李"})
        void unicodeHolderNamesRoundTripExactly(String holder) {
            repository.create(policy("p1", holder, PolicyType.AUTO, LocalDate.of(2026, 1, 1)));

            assertThat(repository.findById("p1")).get().extracting(Policy::holderName).isEqualTo(holder);
        }

        @Test
        void findByIdReturnsEmptyWhenMissing() {
            assertThat(repository.findById("missing")).isEmpty();
        }

        @Test
        void deleteRemovesPolicyAndReleasesItsKey() {
            repository.create(existingPolicy("p1"));

            assertThat(repository.deleteById("p1")).isTrue();
            assertThat(repository.findById("p1")).isEmpty();
            assertThat(keyCount()).isZero();
        }

        @Test
        void deleteReturnsFalseWhenMissing() {
            assertThat(repository.deleteById("missing")).isFalse();
        }
    }

    @Nested
    @DisplayName("regla 2: unicidad de titular + tipo + fecha de inicio")
    class Uniqueness {

        private final LocalDate start = LocalDate.of(2026, 3, 1);

        @Test
        void rejectsDuplicateAndPersistsNothingFromTheFailedTransaction() {
            repository.create(policy("p1", "Ana Gómez", PolicyType.AUTO, start));

            assertThatThrownBy(() -> repository.create(policy("p2", "Ana Gómez", PolicyType.AUTO, start)))
                    .isInstanceOf(DuplicatePolicyException.class);
            // Atomicidad: la póliza p2 no quedó escrita a medias
            assertThat(repository.findById("p2")).isEmpty();
            assertThat(repository.findAll()).hasSize(1);
        }

        @Test
        void rejectsDuplicateWithDifferentCaseAndSpacing() {
            repository.create(policy("p1", "Ana Gómez", PolicyType.AUTO, start));

            assertThatThrownBy(() -> repository.create(policy("p2", "  ANA   gómez ", PolicyType.AUTO, start)))
                    .isInstanceOf(DuplicatePolicyException.class);
        }

        @Test
        void allowsSameHolderWithDifferentTypeOrStartDate() {
            repository.create(policy("p1", "Ana Gómez", PolicyType.AUTO, start));
            repository.create(policy("p2", "Ana Gómez", PolicyType.HOME, start));
            repository.create(policy("p3", "Ana Gómez", PolicyType.AUTO, start.plusDays(1)));

            assertThat(repository.findAll()).hasSize(3);
        }

        @Test
        void deletingFreesTheKeyForANewPolicy() {
            repository.create(policy("p1", "Ana Gómez", PolicyType.AUTO, start));
            repository.deleteById("p1");

            repository.create(policy("p2", "Ana Gómez", PolicyType.AUTO, start));

            assertThat(repository.findById("p2")).isPresent();
        }

        @Test
        @DisplayName("update que cambia la clave libera la vieja y reserva la nueva")
        void updateMovesTheKey() {
            Policy original = policy("p1", "Ana Gómez", PolicyType.AUTO, start);
            repository.create(original);

            repository.update(original, touched(original, "Ana María Gómez", PolicyStatus.ACTIVE));

            assertThat(keyCount()).isEqualTo(1);
            // La clave vieja quedó libre
            repository.create(policy("p2", "Ana Gómez", PolicyType.AUTO, start));
        }

        @Test
        void updateIntoAnExistingKeyIsRejectedAndChangesNothing() {
            Policy ana = policy("p1", "Ana Gómez", PolicyType.AUTO, start);
            Policy luis = policy("p2", "Luis Pérez", PolicyType.AUTO, start);
            repository.create(ana);
            repository.create(luis);

            assertThatThrownBy(() -> repository.update(luis, touched(luis, "Ana Gómez", PolicyStatus.ACTIVE)))
                    .isInstanceOf(DuplicatePolicyException.class);
            assertThat(repository.findById("p2")).contains(luis);
            assertThat(keyCount()).isEqualTo(2);
        }

        @Test
        @DisplayName("update sin cambiar la clave no choca consigo mismo")
        void updateKeepingTheKeyIsAllowed() {
            Policy original = policy("p1", "Ana Gómez", PolicyType.AUTO, start);
            repository.create(original);

            repository.update(original, touched(original, "ANA GÓMEZ", PolicyStatus.CANCELLED));

            assertThat(repository.findById("p1")).get().extracting(Policy::status).isEqualTo(PolicyStatus.CANCELLED);
            assertThat(keyCount()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("bloqueo optimista")
    class OptimisticLocking {

        @Test
        @DisplayName("un update con una versión vieja falla: protege la regla 3 ante carreras")
        void staleUpdateIsRejected() {
            Policy v1 = existingPolicy("p1");
            repository.create(v1);
            Policy v2 = touched(v1, v1.holderName(), PolicyStatus.CANCELLED);
            repository.update(v1, v2);

            // Otro request leyó v1 (aún ACTIVE) e intenta escribir encima de la cancelación
            assertThatThrownBy(() -> repository.update(v1, touched(v1, "Otro", PolicyStatus.ACTIVE)))
                    .isInstanceOf(ConcurrentUpdateException.class);
            assertThat(repository.findById("p1")).contains(v2);
        }
    }

    @Nested
    @DisplayName("paginación del Scan")
    class Pagination {

        @Test
        @DisplayName("con página de 2 y 7 pólizas, findAll recorre las 4 páginas y devuelve las 7")
        void findAllReadsEveryPage() {
            IntStream.rangeClosed(1, 7).forEach(i ->
                    repository.create(policy("p" + i, "Titular " + i, PolicyType.AUTO, LocalDate.of(2026, 1, 1))));

            // Precondición: con limit=2 la tabla de verdad se divide en varias páginas
            long pages = enhanced.table(policiesTable, DynamoPolicyRepository.POLICY_SCHEMA)
                    .scan(ScanEnhancedRequest.builder().limit(2).build()).stream().count();
            assertThat(pages).isGreaterThan(1);

            assertThat(repositoryWithPageSize(2).findAll())
                    .extracting(Policy::policyId)
                    .containsExactlyInAnyOrder("p1", "p2", "p3", "p4", "p5", "p6", "p7");
        }

        @Test
        @DisplayName("tamaño de tabla múltiplo exacto de la página (última página vacía)")
        void exactMultipleOfPageSize() {
            IntStream.rangeClosed(1, 4).forEach(i ->
                    repository.create(policy("p" + i, "Titular " + i, PolicyType.AUTO, LocalDate.of(2026, 1, 1))));

            assertThat(repositoryWithPageSize(2).findAll()).hasSize(4);
        }

        @Test
        void emptyTableReturnsEmptyList() {
            assertThat(repositoryWithPageSize(2).findAll()).isEmpty();
        }
    }
}
