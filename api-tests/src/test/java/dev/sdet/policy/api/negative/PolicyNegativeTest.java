package dev.sdet.policy.api.negative;

import static dev.sdet.policy.api.support.PolicyBuilder.aPolicy;
import static io.restassured.module.jsv.JsonSchemaValidator.matchesJsonSchemaInClasspath;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;

import dev.sdet.policy.api.support.ApiTest;
import dev.sdet.policy.api.support.PolicyClient;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

@ApiTest
@Epic("Policy API")
@Feature("Casos negativos")
class PolicyNegativeTest {

    private static final String ERROR_SCHEMA = "schemas/error.json";

    @Nested
    @DisplayName("400 - reglas de negocio")
    class BusinessValidation {

        @ParameterizedTest(name = "falta {0}")
        @ValueSource(strings = {"holderName", "type", "premium", "startDate", "endDate"})
        void missingRequiredField(String field) {
            String expected = field.equals("holderName") ? "holderName: must not be blank" : field + ": must not be null";

            PolicyClient.create(aPolicy().without(field).build()).then()
                    .statusCode(400)
                    .body(matchesJsonSchemaInClasspath(ERROR_SCHEMA))
                    .body("error", equalTo("Validation failed"))
                    .body("details", hasItem(expected));
        }

        static Stream<Arguments> invalidValues() {
            return Stream.of(
                    Arguments.of("holderName en blanco", aPolicy().with("holderName", "   ").build(),
                            "holderName: must not be blank"),
                    Arguments.of("holderName de 101 caracteres", aPolicy().with("holderName", "x".repeat(101)).build(),
                            "holderName: must be at most 100 characters"),
                    Arguments.of("premium cero", aPolicy().with("premium", 0).build(),
                            "premium: must be greater than 0"),
                    Arguments.of("premium negativo", aPolicy().with("premium", -10.5).build(),
                            "premium: must be greater than 0"),
                    Arguments.of("premium con 3 decimales", aPolicy().with("premium", 10.123).build(),
                            "premium: must have at most 2 decimals"),
                    Arguments.of("holderName de 101 emojis", aPolicy().with("holderName", "😀".repeat(101)).build(),
                            "holderName: must be at most 100 characters"),
                    Arguments.of("endDate igual a startDate",
                            aPolicy().with("startDate", "2026-01-01").with("endDate", "2026-01-01").build(),
                            "endDate: must be after startDate"),
                    Arguments.of("endDate antes de startDate",
                            aPolicy().with("startDate", "2026-01-01").with("endDate", "2025-06-01").build(),
                            "endDate: must be after startDate"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("invalidValues")
        void invalidFieldValue(String description, Map<String, Object> body, String expectedDetail) {
            PolicyClient.create(body).then()
                    .statusCode(400)
                    .body(matchesJsonSchemaInClasspath(ERROR_SCHEMA))
                    .body("details", hasItem(expectedDetail));
        }

        @Test
        @DisplayName("devuelve todos los errores en una sola respuesta")
        void reportsAllErrorsAtOnce() {
            PolicyClient.createRaw("{}").then()
                    .statusCode(400)
                    .body("details", hasItems("holderName: must not be blank", "type: must not be null",
                            "premium: must not be null", "startDate: must not be null", "endDate: must not be null"));
        }

        @Test
        @DisplayName("PUT inválido no modifica la póliza existente")
        void invalidUpdateDoesNotPersist() {
            String id = PolicyClient.createAndGetId(aPolicy().build());

            PolicyClient.update(id, aPolicy().with("premium", -1).build()).then().statusCode(400);

            PolicyClient.get(id).then().statusCode(200).body("premium", equalTo(1200.50f));
        }
    }

    @Nested
    @DisplayName("400 - body mal formado")
    class MalformedBody {

        static Stream<Arguments> malformedBodies() {
            return Stream.of(
                    Arguments.of("JSON truncado", "{\"holderName\":"),
                    Arguments.of("no es JSON", "hola"),
                    Arguments.of("campo desconocido", "{\"holderName\":\"A\",\"isAdmin\":true}"),
                    Arguments.of("enum inválido", "{\"type\":\"BOAT\"}"),
                    Arguments.of("fecha imposible", "{\"startDate\":\"2026-02-30\"}"),
                    Arguments.of("premium como texto", "{\"premium\":\"mil\"}"),
                    Arguments.of("array en vez de objeto", "[]"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("malformedBodies")
        void malformedBodyIsRejected(String description, String rawBody) {
            PolicyClient.createRaw(rawBody).then()
                    .statusCode(400)
                    .body(matchesJsonSchemaInClasspath(ERROR_SCHEMA))
                    .body("error", equalTo("Malformed request body"));
        }

        @Test
        void emptyBodyIsRejected() {
            PolicyClient.createRaw("").then()
                    .statusCode(400)
                    .body(matchesJsonSchemaInClasspath(ERROR_SCHEMA))
                    .body("details", hasItem("body: must not be empty"));
        }
    }

    @Nested
    @DisplayName("404 - recursos inexistentes")
    class NotFound {

        private final String unknownId = UUID.randomUUID().toString();

        @Test
        void getUnknownId() {
            PolicyClient.get(unknownId).then()
                    .statusCode(404)
                    .body(matchesJsonSchemaInClasspath(ERROR_SCHEMA))
                    .body("error", containsString(unknownId));
        }

        @Test
        void updateUnknownIdDoesNotCreateIt() {
            PolicyClient.update(unknownId, aPolicy().build()).then().statusCode(404);

            PolicyClient.get(unknownId).then().statusCode(404);
        }

        @Test
        void deleteUnknownId() {
            PolicyClient.delete(unknownId).then().statusCode(404);
        }

        @Test
        @DisplayName("DELETE dos veces: el segundo da 404")
        void deleteTwice() {
            String id = PolicyClient.createAndGetId(aPolicy().build());

            PolicyClient.delete(id).then().statusCode(204);
            PolicyClient.delete(id).then().statusCode(404);
        }
    }

    @Nested
    @DisplayName("405 - métodos no soportados")
    class MethodNotAllowed {

        @ParameterizedTest(name = "{0} /policies")
        @ValueSource(strings = {"PUT", "DELETE", "PATCH"})
        void onCollection(String method) {
            PolicyClient.spec().request(method, PolicyClient.POLICIES).then()
                    .statusCode(405)
                    .body(matchesJsonSchemaInClasspath(ERROR_SCHEMA));
        }

        @ParameterizedTest(name = "{0} /policies/'{id}'")
        @ValueSource(strings = {"POST", "PATCH"})
        void onItem(String method) {
            PolicyClient.spec().request(method, PolicyClient.POLICY, "any-id").then()
                    .statusCode(405)
                    .body(matchesJsonSchemaInClasspath(ERROR_SCHEMA));
        }
    }
}
