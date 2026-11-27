package dev.sdet.policy.api.contract;

import static dev.sdet.policy.api.support.PolicyBuilder.aPolicy;
import static io.restassured.module.jsv.JsonSchemaValidator.matchesJsonSchemaInClasspath;
import static org.hamcrest.Matchers.startsWith;

import dev.sdet.policy.api.support.ApiTest;
import dev.sdet.policy.api.support.PolicyBuilder;
import dev.sdet.policy.api.support.PolicyClient;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Contrato con los consumidores: forma de las respuestas (JSON Schema con additionalProperties=false,
 * así un campo nuevo o renombrado rompe la prueba) y headers. El SLA de latencia vive en
 * {@link PolicyLatencyTest} porque solo tiene sentido contra AWS real.
 */
@ApiTest
@Epic("Policy API")
@Feature("Contrato")
class PolicyContractTest {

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
        PolicyClient.createAndGetId(aPolicy().with("type", "LIFE").startingOn(PolicyBuilder.todayUtc().plusDays(30)).build());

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
}
