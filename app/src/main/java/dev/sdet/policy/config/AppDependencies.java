package dev.sdet.policy.config;

import dev.sdet.policy.repository.DynamoPolicyRepository;
import dev.sdet.policy.service.PolicyService;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

/**
 * Composition root de la Lambda. Región, credenciales y AWS_ENDPOINT_URL (LocalStack)
 * los resuelve la cadena por defecto del SDK, sin código específico por entorno.
 */
public final class AppDependencies {

    static final String TABLE_NAME_ENV = "TABLE_NAME";
    static final String KEYS_TABLE_NAME_ENV = "KEYS_TABLE_NAME";
    static final String SCAN_PAGE_SIZE_ENV = "SCAN_PAGE_SIZE";

    private AppDependencies() {
    }

    public static PolicyService policyService() {
        DynamoDbClient dynamo = DynamoDbClient.builder()
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .build();
        DynamoDbEnhancedClient enhanced = DynamoDbEnhancedClient.builder().dynamoDbClient(dynamo).build();
        String pageSize = System.getenv(SCAN_PAGE_SIZE_ENV);
        return new PolicyService(new DynamoPolicyRepository(enhanced,
                required(TABLE_NAME_ENV), required(KEYS_TABLE_NAME_ENV),
                pageSize == null || pageSize.isBlank()
                        ? DynamoPolicyRepository.DEFAULT_SCAN_PAGE_SIZE : Integer.parseInt(pageSize)));
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required env var " + name);
        }
        return value;
    }
}
