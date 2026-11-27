package dev.sdet.policy.api.contract;

import static dev.sdet.policy.api.support.PolicyBuilder.aPolicy;
import static io.restassured.module.jsv.JsonSchemaValidator.matchesJsonSchemaInClasspath;
import static org.hamcrest.Matchers.lessThan;
import static org.hamcrest.Matchers.startsWith;

import dev.sdet.policy.api.support.ApiTest;
import dev.sdet.policy.api.support.PolicyClient;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Contrato con los consumidores: forma de las respuestas (JSON Schema con additionalProperties=false,
 * así un campo nuevo o renombrado rompe la prueba), headers y un SLA de latencia en caliente.
 */
@ApiTest
@Epic("Policy API")
@Feature("Contrato")
class PolicyContractTest {

    private static final long WARM_LATENCY_SLA_MS = 3_000;

    @Test
    @DisplayName("todas las respuestas con body son application/json")
    void responsesAreJson() {
        String id = PolicyClient.createAndGetId(aPolicy().build());

        PolicyClient.get(id).then().header("Content-Type", startsWith("application/json"));
        PolicyClient.list().then().header("Content-Type", startsWith("application/json"));
        PolicyClient.get("missing").then().header("Content-Type", startsWith("application/json"));
    }

    @Test
    @DisplayName("la lista cumple el esquema aun con varias pólizas de distintos tipos")
    void listSchemaWithMixedData() {
        PolicyClient.createAndGetId(aPolicy().with("type", "HOME").build());
        PolicyClient.createAndGetId(aPolicy().with("type", "LIFE").with("status", "CANCELLED").build());

        PolicyClient.list().then()
                .statusCode(200)
                .body(matchesJsonSchemaInClasspath("schemas/policy-list.json"));
    }

    @Test
    @DisplayName("el esquema de error se cumple en 400, 404 y 405")
    void errorSchemaAcrossStatusCodes() {
        PolicyClient.createRaw("{}").then().statusCode(400).body(matchesJsonSchemaInClasspath("schemas/error.json"));
        PolicyClient.get("missing").then().statusCode(404).body(matchesJsonSchemaInClasspath("schemas/error.json"));
        PolicyClient.spec().patch(PolicyClient.POLICIES).then()
                .statusCode(405).body(matchesJsonSchemaInClasspath("schemas/error.json"));
    }

    @Test
    @DisplayName("latencia en caliente bajo el SLA (el primer request absorbe el cold start)")
    void warmLatencyWithinSla() {
        String id = PolicyClient.createAndGetId(aPolicy().build()); // calienta la Lambda

        PolicyClient.get(id).then()
                .statusCode(200)
                .time(lessThan(WARM_LATENCY_SLA_MS), TimeUnit.MILLISECONDS);
    }
}
