package dev.sdet.policy.api.crud;

import static dev.sdet.policy.api.support.PolicyBuilder.aPolicy;
import static io.restassured.module.jsv.JsonSchemaValidator.matchesJsonSchemaInClasspath;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.notNullValue;

import dev.sdet.policy.api.support.ApiTest;
import dev.sdet.policy.api.support.PolicyClient;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.restassured.path.json.JsonPath;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.hamcrest.Matchers;

@ApiTest
@Epic("Policy API")
@Feature("CRUD")
class PolicyCrudTest {

    @Test
    @Severity(SeverityLevel.BLOCKER)
    @DisplayName("POST crea la póliza con id generado, estado ACTIVE y los datos enviados")
    void createPolicy() {
        Map<String, Object> request = aPolicy().build();

        PolicyClient.create(request).then()
                .statusCode(201)
                .body(matchesJsonSchemaInClasspath("schemas/policy.json"))
                .body("policyId", notNullValue())
                .body("holderName", equalTo(request.get("holderName")))
                .body("type", equalTo("AUTO"))
                .body("premium", equalTo(1200.50f))
                .body("status", equalTo("ACTIVE"));
    }

    @ParameterizedTest(name = "tipo {0}")
    @ValueSource(strings = {"AUTO", "HOME", "LIFE"})
    void createAcceptsEveryPolicyType(String type) {
        PolicyClient.create(aPolicy().with("type", type).build()).then()
                .statusCode(201)
                .body("type", equalTo(type));
    }

    @Test
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("GET por id devuelve exactamente lo que se creó")
    void getReturnsCreatedPolicy() {
        JsonPath created = PolicyClient.create(aPolicy().build()).then().statusCode(201).extract().jsonPath();

        JsonPath fetched = PolicyClient.get(created.getString("policyId")).then()
                .statusCode(200)
                .body(matchesJsonSchemaInClasspath("schemas/policy.json"))
                .extract().jsonPath();

        assertThat(fetched.getMap("$")).isEqualTo(created.getMap("$"));
    }

    @Test
    @DisplayName("GET /policies incluye la póliza creada (sin asumir que la tabla está vacía)")
    void listContainsCreatedPolicy() {
        String id = PolicyClient.createAndGetId(aPolicy().build());

        PolicyClient.list().then()
                .statusCode(200)
                .body(matchesJsonSchemaInClasspath("schemas/policy-list.json"))
                .body("policyId", hasItem(id));
    }

    @Test
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("PUT reemplaza los datos, conserva createdAt y avanza updatedAt")
    void updatePolicy() {
        JsonPath created = PolicyClient.create(aPolicy().build()).then().statusCode(201).extract().jsonPath();
        String id = created.getString("policyId");
        Map<String, Object> changes = aPolicy()
                .with("holderName", "Titular Actualizado")
                .with("type", "HOME")
                .with("premium", 99.99)
                .with("status", "CANCELLED")
                .build();

        JsonPath updated = PolicyClient.update(id, changes).then()
                .statusCode(200)
                .body(matchesJsonSchemaInClasspath("schemas/policy.json"))
                .body("policyId", equalTo(id))
                .body("holderName", equalTo("Titular Actualizado"))
                .body("type", equalTo("HOME"))
                .body("premium", equalTo(99.99f))
                .body("status", equalTo("CANCELLED"))
                .extract().jsonPath();

        assertThat(updated.getString("createdAt")).isEqualTo(created.getString("createdAt"));
        assertThat(Instant.parse(updated.getString("updatedAt")))
                .isAfter(Instant.parse(created.getString("updatedAt")));

        // El cambio persiste: no basta con que la respuesta del PUT sea correcta
        PolicyClient.get(id).then().statusCode(200).body("status", equalTo("CANCELLED"));
    }

    @Test
    @Severity(SeverityLevel.CRITICAL)
    @DisplayName("DELETE elimina la póliza: 204 y luego GET da 404")
    void deletePolicy() {
        String id = PolicyClient.createAndGetId(aPolicy().build());

        PolicyClient.delete(id).then().statusCode(204);

        PolicyClient.get(id).then().statusCode(404);
    }

    @ParameterizedTest(name = "titular \"{0}\"")
    @ValueSource(strings = {"José Peña Muñoz", "O'Brien", "Ana \"La Jefa\" Ruiz", "Zoë 😀🚗🏠", "北京 李", "Ñandú"})
    @DisplayName("titulares con tildes, ñ, comillas y emojis se guardan y leen byte a byte")
    void unicodeHolderNamesRoundTrip(String holder) {
        String id = PolicyClient.create(aPolicy().with("holderName", holder).build()).then()
                .statusCode(201)
                .body("holderName", equalTo(holder))
                .extract().path("policyId");

        PolicyClient.get(id).then().statusCode(200).body("holderName", equalTo(holder));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"1 carácter", "100 caracteres", "100 emojis"})
    @DisplayName("límites exactos del nombre se aceptan")
    void holderNameBoundariesAreAccepted(String boundary) {
        String holder = switch (boundary) {
            case "1 carácter" -> "A";
            case "100 caracteres" -> "x".repeat(100);
            default -> "😀".repeat(100); // 100 code points (200 chars UTF-16)
        };

        PolicyClient.create(aPolicy().with("holderName", holder).build()).then()
                .statusCode(201)
                .body("holderName", equalTo(holder));
    }

    @Test
    @DisplayName("GET /policies devuelve todo aunque el Scan necesite varias páginas")
    void listSpansMultipleScanPages() {
        // En LocalStack el Scan pagina de a 5 (scan_page_size): 7 pólizas fuerzan al menos 2 páginas
        List<String> ids = IntStream.range(0, 7)
                .mapToObj(i -> PolicyClient.createAndGetId(aPolicy().build()))
                .toList();

        PolicyClient.list().then()
                .statusCode(200)
                .body("policyId", Matchers.hasItems(ids.toArray(String[]::new)));
    }

    @Test
    @DisplayName("Regresión: premium conserva 2 decimales al leer desde DynamoDB")
    void premiumKeepsTwoDecimalsOnRead() {
        String id = PolicyClient.createAndGetId(aPolicy().with("premium", 1200.50).build());

        String raw = PolicyClient.get(id).then().statusCode(200).extract().asString();

        assertThat(raw).contains("\"premium\":1200.50");
    }
}
