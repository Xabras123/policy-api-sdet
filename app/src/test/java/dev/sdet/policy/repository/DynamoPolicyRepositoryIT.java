package dev.sdet.policy.repository;

import static dev.sdet.policy.support.PolicyFixtures.existingPolicy;
import static org.assertj.core.api.Assertions.assertThat;

import dev.sdet.policy.model.Policy;
import dev.sdet.policy.model.PolicyStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.containers.localstack.LocalStackContainer.Service;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

/** Integración real contra DynamoDB de LocalStack: valida el mapeo de tipos y la semántica del SDK. */
@Testcontainers
class DynamoPolicyRepositoryIT {

    @Container
    static final LocalStackContainer LOCALSTACK = new LocalStackContainer(
            DockerImageName.parse(System.getProperty("localstack.image", "localstack/localstack:4.0.3")))
            .withServices(Service.DYNAMODB);

    private static DynamoDbEnhancedClient enhanced;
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

    /** Tabla nueva por prueba: aislamiento total, sin depender del orden de ejecución. */
    @BeforeEach
    void createTable() {
        String tableName = "policies-" + UUID.randomUUID();
        enhanced.table(tableName, DynamoPolicyRepository.SCHEMA).createTable();
        repository = new DynamoPolicyRepository(enhanced, tableName);
    }

    @Test
    void savesAndReadsBackAllFieldsWithoutPrecisionLoss() {
        Policy original = new Policy("p1", "Ana Gómez", existingPolicy("x").type(), new BigDecimal("1200.55"),
                existingPolicy("x").startDate(), existingPolicy("x").endDate(), PolicyStatus.CANCELLED,
                Instant.parse("2026-01-01T10:00:00.123Z"), Instant.parse("2026-02-01T10:00:00Z"));

        repository.save(original);

        assertThat(repository.findById("p1")).contains(original);
    }

    /** Regresión: DynamoDB devuelve 1200.5; el contrato de la API exige 1200.50 en todas las respuestas. */
    @Test
    void premiumKeepsTwoDecimalsAfterRoundTrip() {
        repository.save(existingPolicy("p1"));

        assertThat(repository.findById("p1")).get()
                .extracting(p -> p.premium().toPlainString()).isEqualTo("1200.50");
    }

    @Test
    void findByIdReturnsEmptyWhenMissing() {
        assertThat(repository.findById("missing")).isEmpty();
    }

    @Test
    void saveOverwritesExistingItem() {
        repository.save(existingPolicy("p1"));
        Policy changed = new Policy("p1", "Otro Nombre", existingPolicy("p1").type(), BigDecimal.TEN,
                existingPolicy("p1").startDate(), existingPolicy("p1").endDate(), PolicyStatus.EXPIRED,
                existingPolicy("p1").createdAt(), Instant.parse("2026-03-01T00:00:00Z"));

        repository.save(changed);

        assertThat(repository.findById("p1")).contains(changed);
        assertThat(repository.findAll()).hasSize(1);
    }

    @Test
    void findAllReturnsEveryItem() {
        repository.save(existingPolicy("a"));
        repository.save(existingPolicy("b"));
        repository.save(existingPolicy("c"));

        assertThat(repository.findAll()).extracting(Policy::policyId).containsExactlyInAnyOrder("a", "b", "c");
    }

    @Test
    void findAllOnEmptyTableReturnsEmptyList() {
        assertThat(repository.findAll()).isEmpty();
    }

    @Test
    void deleteReturnsTrueAndRemovesItem() {
        repository.save(existingPolicy("p1"));

        assertThat(repository.deleteById("p1")).isTrue();
        assertThat(repository.findById("p1")).isEmpty();
    }

    @Test
    void deleteReturnsFalseWhenMissing() {
        assertThat(repository.deleteById("missing")).isFalse();
    }
}
