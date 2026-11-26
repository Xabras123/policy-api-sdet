package dev.sdet.policy.handler;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayV2HTTPResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sdet.policy.config.AppDependencies;
import dev.sdet.policy.model.PolicyRequest;
import dev.sdet.policy.service.PolicyNotFoundException;
import dev.sdet.policy.service.PolicyService;
import dev.sdet.policy.validation.ValidationException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Una sola Lambda con router interno para /policies y /policies/{id}. */
public class PolicyHandler implements RequestHandler<APIGatewayV2HTTPEvent, APIGatewayV2HTTPResponse> {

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
    public APIGatewayV2HTTPResponse handleRequest(APIGatewayV2HTTPEvent event, Context context) {
        try {
            String method = event.getRequestContext().getHttp().getMethod();
            String path = event.getRawPath() == null ? "" : event.getRawPath();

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
                        yield APIGatewayV2HTTPResponse.builder().withStatusCode(204).build();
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
        } catch (RuntimeException e) {
            if (context != null) {
                context.getLogger().log("Unhandled error: " + e);
            }
            return error(500, "Internal server error", List.of());
        }
    }

    private PolicyRequest parseBody(APIGatewayV2HTTPEvent event) {
        String body = event.getBody();
        if (body == null || body.isBlank()) {
            throw new ValidationException(List.of("body: must not be empty"));
        }
        if (event.getIsBase64Encoded()) {
            body = new String(Base64.getDecoder().decode(body));
        }
        try {
            return mapper.readValue(body, PolicyRequest.class);
        } catch (JsonProcessingException e) {
            throw new MalformedBodyException(e.getOriginalMessage());
        }
    }

    private APIGatewayV2HTTPResponse json(int status, Object payload) {
        try {
            return APIGatewayV2HTTPResponse.builder()
                    .withStatusCode(status)
                    .withHeaders(JSON_HEADERS)
                    .withBody(mapper.writeValueAsString(payload))
                    .build();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize response", e);
        }
    }

    private APIGatewayV2HTTPResponse error(int status, String message, List<String> details) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", message);
        body.put("details", details);
        return json(status, body);
    }

    private APIGatewayV2HTTPResponse methodNotAllowed() {
        return error(405, "Method not allowed", List.of());
    }

    private static final class MalformedBodyException extends RuntimeException {
        MalformedBodyException(String message) {
            super(message);
        }
    }
}
