package dev.sdet.policy.api.support;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Test data builder sobre un Map (no reutiliza clases del módulo app): las pruebas son caja negra
 * y pueden enviar payloads inválidos (campos faltantes, tipos incorrectos) sin pelear con tipos Java.
 * <p>
 * Por la regla de no duplicados, cada póliza lleva un titular único y una fecha de inicio pasada
 * aleatoria: así las pruebas no chocan entre sí ni al re-ejecutarse contra un entorno ya usado.
 */
public final class PolicyBuilder {

    private final Map<String, Object> fields = new LinkedHashMap<>();

    private PolicyBuilder() {
        LocalDate start = LocalDate.of(2000, 1, 1).plusDays(ThreadLocalRandom.current().nextInt(9_000));
        fields.put("holderName", "API Test " + UUID.randomUUID().toString().substring(0, 8));
        fields.put("type", "AUTO");
        fields.put("premium", 1200.50);
        fields.put("startDate", start.toString());
        fields.put("endDate", start.plusYears(1).toString());
    }

    public static PolicyBuilder aPolicy() {
        return new PolicyBuilder();
    }

    /** "Hoy" según el servidor: UTC. */
    public static LocalDate todayUtc() {
        return LocalDate.now(ZoneOffset.UTC);
    }

    public PolicyBuilder startingOn(LocalDate start) {
        fields.put("startDate", start.toString());
        fields.put("endDate", start.plusYears(1).toString());
        return this;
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
