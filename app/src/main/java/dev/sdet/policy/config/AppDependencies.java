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

    private AppDependencies() {
    }

    public static PolicyService policyService() {
        String tableName = System.getenv(TABLE_NAME_ENV);
        if (tableName == null || tableName.isBlank()) {
            throw new IllegalStateException("Missing required env var " + TABLE_NAME_ENV);
        }
        DynamoDbClient dynamo = DynamoDbClient.builder()
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .build();
        DynamoDbEnhancedClient enhanced = DynamoDbEnhancedClient.builder().dynamoDbClient(dynamo).build();
        return new PolicyService(new DynamoPolicyRepository(enhanced, tableName));
    }
}
