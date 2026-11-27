package dev.sdet.policy.handler;

import static dev.sdet.policy.support.PolicyFixtures.existingPolicy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.amazonaws.services.lambda.runtime.events.APIGatewayProxyRequestEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayProxyResponseEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sdet.policy.error.DuplicatePolicyException;
import dev.sdet.policy.error.PolicyClosedException;
import dev.sdet.policy.model.PolicyRequest;
import dev.sdet.policy.model.PolicyStatus;
import dev.sdet.policy.model.PolicyType;
import dev.sdet.policy.service.PolicyNotFoundException;
import dev.sdet.policy.service.PolicyService;
import dev.sdet.policy.validation.ValidationException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PolicyHandlerTest {

    private static final String VALID_BODY = """
            {"holderName":"Ana Gómez","type":"AUTO","premium":1200.50,
             "startDate":"2026-01-01","endDate":"2027-01-01"}""";

    private final ObjectMapper json = new ObjectMapper();

    @Mock
    private PolicyService service;

    private PolicyHandler handler;

    @BeforeEach
    void setUp() {
        handler = new PolicyHandler(service);
    }

    @Nested
    class HappyPath {

        @Test
        void postCreatesPolicyAndReturns201() throws Exception {
            when(service.create(any())).thenReturn(existingPolicy("p1"));

            APIGatewayProxyResponseEvent res = handler.handleRequest(event("POST", "/policies", VALID_BODY), null);

            assertThat(res.getStatusCode()).isEqualTo(201);
            assertThat(res.getHeaders()).containsEntry("Content-Type", "application/json");
            JsonNode body = json.readTree(res.getBody());
            assertThat(body.get("policyId").asText()).isEqualTo("p1");
            assertThat(body.get("startDate").asText()).isEqualTo("2026-01-01");
            assertThat(body.get("createdAt").asText()).isEqualTo("2026-01-01T10:00:00Z");
        }

        @Test
        void postParsesBodyIntoRequest() {
            when(service.create(any())).thenReturn(existingPolicy("p1"));

            handler.handleRequest(event("POST", "/policies", VALID_BODY), null);

            ArgumentCaptor<PolicyRequest> captor = ArgumentCaptor.forClass(PolicyRequest.class);
            verify(service).create(captor.capture());
            assertThat(captor.getValue().type()).isEqualTo(PolicyType.AUTO);
            assertThat(captor.getValue().premium()).isEqualByComparingTo(new BigDecimal("1200.50"));
        }

        @Test
        void decodesBase64Body() {
            when(service.create(any())).thenReturn(existingPolicy("p1"));
            APIGatewayProxyRequestEvent e = event("POST", "/policies",
                    Base64.getEncoder().encodeToString(VALID_BODY.getBytes(StandardCharsets.UTF_8)));
            e.setIsBase64Encoded(true);

            assertThat(handler.handleRequest(e, null).getStatusCode()).isEqualTo(201);
        }

        @Test
        void getListReturns200WithArray() throws Exception {
            when(service.list()).thenReturn(List.of(existingPolicy("a"), existingPolicy("b")));

            APIGatewayProxyResponseEvent res = handler.handleRequest(event("GET", "/policies", null), null);

            assertThat(res.getStatusCode()).isEqualTo(200);
            assertThat(json.readTree(res.getBody())).hasSize(2);
        }

        @Test
        void getByIdReturns200() {
            when(service.get("p1")).thenReturn(existingPolicy("p1"));

            assertThat(handler.handleRequest(event("GET", "/policies/p1", null), null).getStatusCode())
                    .isEqualTo(200);
        }

        @Test
        void putReturns200() {
            when(service.update(eq("p1"), any())).thenReturn(existingPolicy("p1"));

            assertThat(handler.handleRequest(event("PUT", "/policies/p1", VALID_BODY), null).getStatusCode())
                    .isEqualTo(200);
        }

        @Test
        void deleteReturns204WithoutBody() {
            APIGatewayProxyResponseEvent res = handler.handleRequest(event("DELETE", "/policies/p1", null), null);

            assertThat(res.getStatusCode()).isEqualTo(204);
            assertThat(res.getBody()).isNull();
            verify(service).delete("p1");
        }

        @Test
        void acceptsTrailingSlash() {
            when(service.get("p1")).thenReturn(existingPolicy("p1"));

            assertThat(handler.handleRequest(event("GET", "/policies/p1/", null), null).getStatusCode())
                    .isEqualTo(200);
        }
    }

    @Nested
    class Errors {

        @Test
        void validationErrorReturns400WithDetails() throws Exception {
            when(service.create(any())).thenThrow(new ValidationException(List.of("premium: must not be null")));

            APIGatewayProxyResponseEvent res = handler.handleRequest(event("POST", "/policies", VALID_BODY), null);

            assertThat(res.getStatusCode()).isEqualTo(400);
            JsonNode body = json.readTree(res.getBody());
            assertThat(body.get("error").asText()).isEqualTo("Validation failed");
            assertThat(body.get("details").get(0).asText()).isEqualTo("premium: must not be null");
        }

        @ParameterizedTest(name = "body inválido: {0}")
        @CsvSource(delimiter = '|', value = {
                "malformed JSON       | {\"holderName\":",
                "unknown field        | {\"holderName\":\"A\",\"hacker\":true}",
                "invalid enum         | {\"type\":\"BOAT\"}",
                "invalid date         | {\"startDate\":\"2026-13-45\"}",
                "wrong type           | {\"premium\":\"abc\"}"
        })
        void malformedBodyReturns400WithoutCallingService(String description, String body) throws Exception {
            APIGatewayProxyResponseEvent res = handler.handleRequest(event("POST", "/policies", body), null);

            assertThat(res.getStatusCode()).isEqualTo(400);
            assertThat(json.readTree(res.getBody()).get("error").asText()).isEqualTo("Malformed request body");
            verifyNoInteractions(service);
        }

        @Test
        void emptyBodyReturns400() {
            APIGatewayProxyResponseEvent res = handler.handleRequest(event("POST", "/policies", "  "), null);

            assertThat(res.getStatusCode()).isEqualTo(400);
            verifyNoInteractions(service);
        }

        @Test
        void notFoundReturns404() {
            when(service.get("nope")).thenThrow(new PolicyNotFoundException("nope"));

            assertThat(handler.handleRequest(event("GET", "/policies/nope", null), null).getStatusCode())
                    .isEqualTo(404);
        }

        @Test
        void duplicateReturns409() throws Exception {
            when(service.create(any())).thenThrow(new DuplicatePolicyException());

            APIGatewayProxyResponseEvent res = handler.handleRequest(event("POST", "/policies", VALID_BODY), null);

            assertThat(res.getStatusCode()).isEqualTo(409);
            assertThat(json.readTree(res.getBody()).get("error").asText()).contains("already exists");
        }

        @Test
        void closedPolicyUpdateReturns409() throws Exception {
            when(service.update(eq("p1"), any())).thenThrow(new PolicyClosedException("p1", PolicyStatus.CANCELLED));

            APIGatewayProxyResponseEvent res = handler.handleRequest(event("PUT", "/policies/p1", VALID_BODY), null);

            assertThat(res.getStatusCode()).isEqualTo(409);
            assertThat(json.readTree(res.getBody()).get("error").asText()).contains("CANCELLED");
        }

        @Test
        void deleteMissingReturns404() {
            doThrow(new PolicyNotFoundException("nope")).when(service).delete("nope");

            assertThat(handler.handleRequest(event("DELETE", "/policies/nope", null), null).getStatusCode())
                    .isEqualTo(404);
        }

        @ParameterizedTest
        @CsvSource({"DELETE,/policies", "PUT,/policies", "PATCH,/policies/p1", "POST,/policies/p1"})
        void unsupportedMethodReturns405(String method, String path) {
            assertThat(handler.handleRequest(event(method, path, null), null).getStatusCode()).isEqualTo(405);
            verifyNoInteractions(service);
        }

        @ParameterizedTest
        @CsvSource({"/", "/claims", "/policies/a/b"})
        void unknownRouteReturns404(String path) {
            assertThat(handler.handleRequest(event("GET", path, null), null).getStatusCode()).isEqualTo(404);
        }

        @Test
        void unexpectedErrorReturns500WithoutLeakingDetails() throws Exception {
            when(service.list()).thenThrow(new IllegalStateException("db password=secret"));

            APIGatewayProxyResponseEvent res = handler.handleRequest(event("GET", "/policies", null), null);

            assertThat(res.getStatusCode()).isEqualTo(500);
            assertThat(res.getBody()).doesNotContain("secret");
        }
    }

    private static APIGatewayProxyRequestEvent event(String method, String path, String body) {
        return new APIGatewayProxyRequestEvent().withHttpMethod(method).withPath(path).withBody(body);
    }
}
