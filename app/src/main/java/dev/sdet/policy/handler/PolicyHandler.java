package dev.sdet.policy.handler;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayProxyRequestEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayProxyResponseEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sdet.policy.config.AppDependencies;
import dev.sdet.policy.error.ConflictException;
import dev.sdet.policy.model.PolicyRequest;
import dev.sdet.policy.service.PolicyNotFoundException;
import dev.sdet.policy.service.PolicyService;
import dev.sdet.policy.validation.ValidationException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Una sola Lambda con router interno para /policies y /policies/{id}, detrás de API Gateway REST (v1)
 * con integración proxy. Se usa v1 porque LocalStack Community no soporta HTTP API (v2): paridad local/AWS.
 */
public class PolicyHandler implements RequestHandler<APIGatewayProxyRequestEvent, APIGatewayProxyResponseEvent> {

    private static final Pattern COLLECTION = Pattern.compile("^/policies/?$");
    private static final Pattern ITEM = Pattern.compile("^/policies/([^/]+)/?$");
    private static final Map<String, String> JSON_HEADERS = Map.of("Content-Type", "application/json");

    private final PolicyService service;
    private final ObjectMapper mapper = JsonMapper.create();

    /** Lo usa el runtime de Lambda: el cliente se crea una vez por contenedor y se reutiliza (warm starts). */
    public PolicyHandler() {
        this(AppDependencies.policyService());
    }

    public PolicyHandler(PolicyService service) {
        this.service = service;
    }

    @Override
    public APIGatewayProxyResponseEvent handleRequest(APIGatewayProxyRequestEvent event, Context context) {
        try {
            String method = event.getHttpMethod() == null ? "" : event.getHttpMethod();
            String path = event.getPath() == null ? "" : event.getPath();

            if (COLLECTION.matcher(path).matches()) {
                return switch (method) {
                    case "GET" -> json(200, service.list());
                    case "POST" -> json(201, service.create(parseBody(event)));
                    default -> methodNotAllowed();
                };
            }
            Matcher item = ITEM.matcher(path);
            if (item.matches()) {
                String id = item.group(1);
                return switch (method) {
                    case "GET" -> json(200, service.get(id));
                    case "PUT" -> json(200, service.update(id, parseBody(event)));
                    case "DELETE" -> {
                        service.delete(id);
                        yield new APIGatewayProxyResponseEvent().withStatusCode(204);
                    }
                    default -> methodNotAllowed();
                };
            }
            return error(404, "Route not found", List.of());
        } catch (ValidationException e) {
            return error(400, "Validation failed", e.errors());
        } catch (MalformedBodyException e) {
            return error(400, "Malformed request body", List.of(e.getMessage()));
        } catch (PolicyNotFoundException e) {
            return error(404, e.getMessage(), List.of());
        } catch (ConflictException e) {
            return error(409, e.getMessage(), List.of());
        } catch (RuntimeException e) {
            if (context != null) {
                context.getLogger().log("Unhandled error: " + e);
            }
            return error(500, "Internal server error", List.of());
        }
    }

    private PolicyRequest parseBody(APIGatewayProxyRequestEvent event) {
        String body = event.getBody();
        if (body == null || body.isBlank()) {
            throw new ValidationException(List.of("body: must not be empty"));
        }
        if (Boolean.TRUE.equals(event.getIsBase64Encoded())) {
            body = new String(Base64.getDecoder().decode(body), StandardCharsets.UTF_8);
        }
        try {
            return mapper.readValue(body, PolicyRequest.class);
        } catch (JsonProcessingException e) {
            throw new MalformedBodyException(e.getOriginalMessage());
        }
    }

    private APIGatewayProxyResponseEvent json(int status, Object payload) {
        try {
            return new APIGatewayProxyResponseEvent()
                    .withStatusCode(status)
                    .withHeaders(JSON_HEADERS)
                    .withBody(mapper.writeValueAsString(payload));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize response", e);
        }
    }

    private APIGatewayProxyResponseEvent error(int status, String message, List<String> details) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", message);
        body.put("details", details);
        return json(status, body);
    }

    private APIGatewayProxyResponseEvent methodNotAllowed() {
        return error(405, "Method not allowed", List.of());
    }

    private static final class MalformedBodyException extends RuntimeException {
        MalformedBodyException(String message) {
            super(message);
        }
    }
}
