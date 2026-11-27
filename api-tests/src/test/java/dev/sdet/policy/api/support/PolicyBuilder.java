package dev.sdet.policy.api.support;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Test data builder sobre un Map (no reutiliza clases del módulo app): las pruebas son caja negra
 * y pueden enviar payloads inválidos (campos faltantes, tipos incorrectos) sin pelear con tipos Java.
 * Cada póliza lleva un holderName único para no depender de datos de otras pruebas.
 */
public final class PolicyBuilder {

    private final Map<String, Object> fields = new LinkedHashMap<>();

    private PolicyBuilder() {
        fields.put("holderName", "API Test " + UUID.randomUUID().toString().substring(0, 8));
        fields.put("type", "AUTO");
        fields.put("premium", 1200.50);
        fields.put("startDate", "2026-01-01");
        fields.put("endDate", "2027-01-01");
    }

    public static PolicyBuilder aPolicy() {
        return new PolicyBuilder();
    }

    public PolicyBuilder with(String field, Object value) {
        fields.put(field, value);
        return this;
    }

    public PolicyBuilder without(String field) {
        fields.remove(field);
        return this;
    }

    public Map<String, Object> build() {
        return new LinkedHashMap<>(fields);
    }
}
