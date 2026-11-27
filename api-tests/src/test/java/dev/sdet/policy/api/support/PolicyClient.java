package dev.sdet.policy.api.support;

import static io.restassured.RestAssured.given;

import io.qameta.allure.restassured.AllureRestAssured;
import io.restassured.builder.RequestSpecBuilder;
import io.restassured.config.HttpClientConfig;
import io.restassured.config.RestAssuredConfig;
import io.restassured.filter.log.LogDetail;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

/**
 * Cliente delgado de la API: las pruebas expresan intención (create/get/...) y no detalles HTTP.
 * Devuelve Response para que cada prueba haga sus propias aserciones.
 */
public final class PolicyClient {

    public static final String POLICIES = "/policies";
    public static final String POLICY = "/policies/{id}";

    /**
     * RestAssured no tiene timeout por defecto: un request colgado esperaría para siempre.
     * 60 s cubre el cold start de Java en LocalStack y falla rápido y claro si algo no responde.
     */
    private static final int TIMEOUT_MS = 60_000;
    private static final RestAssuredConfig CONFIG = RestAssuredConfig.config().httpClient(HttpClientConfig.httpClientConfig()
            .setParam("http.connection.timeout", TIMEOUT_MS)
            .setParam("http.socket.timeout", TIMEOUT_MS)
            .setParam("http.connection-manager.timeout", (long) TIMEOUT_MS));

    private PolicyClient() {
    }

    public static RequestSpecification spec() {
        return given().spec(new RequestSpecBuilder()
                .setBaseUri(ApiEnvironment.baseUrl())
                .setConfig(CONFIG)
                .setContentType(ContentType.JSON)
                .setAccept(ContentType.JSON)
                .addFilter(new AllureRestAssured()) // adjunta request/response al reporte
                .log(LogDetail.URI)
                .build());
    }

    public static Response create(Object body) {
        return spec().body(body).post(POLICIES);
    }

    public static Response createRaw(String rawJson) {
        return spec().body(rawJson).post(POLICIES);
    }

    public static Response get(String id) {
        return spec().get(POLICY, id);
    }

    public static Response list() {
        return spec().get(POLICIES);
    }

    public static Response update(String id, Object body) {
        return spec().body(body).put(POLICY, id);
    }

    public static Response delete(String id) {
        return spec().delete(POLICY, id);
    }

    /** Crea una póliza y devuelve su id, verificando el 201 para fallar rápido en el arrange. */
    public static String createAndGetId(Object body) {
        return create(body).then().statusCode(201).extract().path("policyId");
    }
}
