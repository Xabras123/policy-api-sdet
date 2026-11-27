package dev.sdet.policy.api.rules;

import static dev.sdet.policy.api.support.PolicyBuilder.aPolicy;
import static dev.sdet.policy.api.support.PolicyBuilder.todayUtc;
import static io.restassured.module.jsv.JsonSchemaValidator.matchesJsonSchemaInClasspath;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;

import dev.sdet.policy.api.support.ApiTest;
import dev.sdet.policy.api.support.PolicyClient;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Story;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Reglas de negocio documentadas en el README, verificadas de punta a punta. */
@ApiTest
@Epic("Policy API")
@Feature("Reglas de negocio")
class PolicyBusinessRulesTest {

    private static final String ERROR_SCHEMA = "schemas/error.json";

    @Nested
    @Story("Regla 1: el servidor calcula el estado al crear")
    @DisplayName("Regla 1: estado inicial")
    class InitialStatus {

        @Test
        void pastStartDateIsActive() {
            PolicyClient.create(aPolicy().startingOn(todayUtc().minusDays(10)).build()).then()
                    .statusCode(201).body("status", equalTo("ACTIVE"));
        }

        /** Límite: "hoy" en UTC. Puede fallar si la prueba cruza la medianoche UTC justo entre cliente y servidor. */
        @Test
        void todayStartDateIsActive() {
            PolicyClient.create(aPolicy().startingOn(todayUtc()).build()).then()
                    .statusCode(201).body("status", equalTo("ACTIVE"));
        }

        @Test
        void futureStartDateIsPending() {
            PolicyClient.create(aPolicy().startingOn(todayUtc().plusDays(2)).build()).then()
                    .statusCode(201).body("status", equalTo("PENDING"));
        }

        @ParameterizedTest(name = "status={0} => 400")
        @ValueSource(strings = {"ACTIVE", "PENDING", "CANCELLED", "EXPIRED"})
        void clientSentStatusIsRejectedAndNothingIsPersisted(String status) {
            Map<String, Object> policy = aPolicy().build();
            Map<String, Object> withStatus = new java.util.LinkedHashMap<>(policy);
            withStatus.put("status", status);

            PolicyClient.create(withStatus).then()
                    .statusCode(400)
                    .body(matchesJsonSchemaInClasspath(ERROR_SCHEMA))
                    .body("details", hasItem("status: must not be provided on create; it is computed by the server"));

            // Si algo se hubiera guardado, este create daría 409 por duplicado
            PolicyClient.create(policy).then().statusCode(201);
        }
    }

    @Nested
    @Story("Regla 2: no hay dos pólizas con el mismo titular, tipo y fecha de inicio")
    @DisplayName("Regla 2: duplicados")
    class Duplicates {

        @Test
        void exactDuplicateIsRejectedWith409() {
            Map<String, Object> policy = aPolicy().build();
            PolicyClient.create(policy).then().statusCode(201);

            PolicyClient.create(policy).then()
                    .statusCode(409)
                    .body(matchesJsonSchemaInClasspath(ERROR_SCHEMA))
                    .body("error", containsString("already exists"));
        }

        @Test
        @DisplayName("mayúsculas y espacios distintos siguen siendo el mismo titular")
        void duplicateIgnoresCaseAndSpacing() {
            Map<String, Object> policy = aPolicy().with("holderName", "Ana Gómez " + System.nanoTime()).build();
            PolicyClient.create(policy).then().statusCode(201);
            String variant = "  " + ((String) policy.get("holderName")).toUpperCase().replace(" ", "   ") + " ";

            PolicyClient.create(aPolicy().with("holderName", variant)
                    .with("startDate", policy.get("startDate")).with("endDate", policy.get("endDate")).build())
                    .then().statusCode(409);
        }

        @Test
        @DisplayName("cambiar premium o endDate no evita el duplicado")
        void nonKeyFieldsDoNotMatter() {
            Map<String, Object> policy = aPolicy().build();
            PolicyClient.create(policy).then().statusCode(201);
            Map<String, Object> sameKey = new java.util.LinkedHashMap<>(policy);
            sameKey.put("premium", 5.00);
            sameKey.put("endDate", LocalDate.parse((String) policy.get("endDate")).plusYears(3).toString());

            PolicyClient.create(sameKey).then().statusCode(409);
        }

        @Test
        void sameHolderWithDifferentTypeIsAllowed() {
            Map<String, Object> policy = aPolicy().build();
            PolicyClient.create(policy).then().statusCode(201);
            Map<String, Object> otherType = new java.util.LinkedHashMap<>(policy);
            otherType.put("type", "HOME");

            PolicyClient.create(otherType).then().statusCode(201);
        }

        @Test
        void sameHolderWithDifferentStartDateIsAllowed() {
            Map<String, Object> policy = aPolicy().build();
            PolicyClient.create(policy).then().statusCode(201);
            LocalDate otherStart = LocalDate.parse((String) policy.get("startDate")).plusDays(1);

            PolicyClient.create(aPolicy().with("holderName", policy.get("holderName")).startingOn(otherStart).build())
                    .then().statusCode(201);
        }

        @Test
        @DisplayName("borrar la póliza libera la combinación para volver a crearla")
        void deleteReleasesTheCombination() {
            Map<String, Object> policy = aPolicy().build();
            String id = PolicyClient.createAndGetId(policy);
            PolicyClient.delete(id).then().statusCode(204);

            PolicyClient.create(policy).then().statusCode(201);
        }

        @Test
        @DisplayName("PUT que convertiría una póliza en duplicado de otra => 409 y no cambia nada")
        void updateIntoDuplicateIsRejected() {
            Map<String, Object> first = aPolicy().build();
            PolicyClient.create(first).then().statusCode(201);
            Map<String, Object> second = aPolicy().with("startDate", first.get("startDate"))
                    .with("endDate", first.get("endDate")).build();
            String secondId = PolicyClient.createAndGetId(second);

            PolicyClient.update(secondId, aPolicy().with("holderName", first.get("holderName"))
                            .with("startDate", first.get("startDate")).with("endDate", first.get("endDate")).build())
                    .then().statusCode(409);

            PolicyClient.get(secondId).then().statusCode(200).body("holderName", equalTo(second.get("holderName")));
        }
    }

    @Nested
    @Story("Regla 3: una póliza EXPIRED o CANCELLED no se puede actualizar")
    @DisplayName("Regla 3: pólizas cerradas")
    class ClosedPolicies {

        @ParameterizedTest(name = "{0} => 409")
        @ValueSource(strings = {"CANCELLED", "EXPIRED"})
        void closedPolicyCannotBeUpdated(String closedStatus) {
            Map<String, Object> policy = aPolicy().build();
            String id = PolicyClient.createAndGetId(policy);
            Map<String, Object> close = new java.util.LinkedHashMap<>(policy);
            close.put("status", closedStatus);
            PolicyClient.update(id, close).then().statusCode(200).body("status", equalTo(closedStatus));

            Map<String, Object> change = new java.util.LinkedHashMap<>(policy);
            change.put("premium", 1.00);
            PolicyClient.update(id, change).then()
                    .statusCode(409)
                    .body(matchesJsonSchemaInClasspath(ERROR_SCHEMA))
                    .body("error", containsString(closedStatus));

            // La póliza sigue igual: ni el premium ni el estado cambiaron
            PolicyClient.get(id).then().statusCode(200)
                    .body("status", equalTo(closedStatus))
                    .body("premium", equalTo(1200.50f));
        }

        @Test
        @DisplayName("tampoco se puede reabrir una póliza cancelada")
        void cancelledPolicyCannotBeReactivated() {
            Map<String, Object> policy = aPolicy().build();
            String id = PolicyClient.createAndGetId(policy);
            Map<String, Object> cancel = new java.util.LinkedHashMap<>(policy);
            cancel.put("status", "CANCELLED");
            PolicyClient.update(id, cancel).then().statusCode(200);

            Map<String, Object> reopen = new java.util.LinkedHashMap<>(policy);
            reopen.put("status", "ACTIVE");
            PolicyClient.update(id, reopen).then().statusCode(409);
        }

        @Test
        @DisplayName("una póliza PENDING sí se puede actualizar")
        void pendingPolicyCanBeUpdated() {
            Map<String, Object> pending = aPolicy().startingOn(todayUtc().plusDays(5)).build();
            String id = PolicyClient.createAndGetId(pending);
            Map<String, Object> change = new java.util.LinkedHashMap<>(pending);
            change.put("premium", 50.00);

            PolicyClient.update(id, change).then()
                    .statusCode(200)
                    .body("status", equalTo("PENDING"))
                    .body("premium", equalTo(50.00f));
        }
    }
}
