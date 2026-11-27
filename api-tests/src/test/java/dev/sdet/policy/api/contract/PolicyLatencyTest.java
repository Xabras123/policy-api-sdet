package dev.sdet.policy.api.contract;

import static dev.sdet.policy.api.support.PolicyBuilder.aPolicy;
import static org.hamcrest.Matchers.lessThan;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.sdet.policy.api.support.ApiEnvironment;
import dev.sdet.policy.api.support.ApiTest;
import dev.sdet.policy.api.support.AwsOnly;
import dev.sdet.policy.api.support.PolicyClient;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** SLA de latencia: solo contra AWS real. En LocalStack los tiempos no dicen nada del entorno productivo. */
@ApiTest
@AwsOnly
@Epic("Policy API")
@Feature("Rendimiento")
class PolicyLatencyTest {

    private static final long WARM_LATENCY_SLA_MS = 1_000;

    @BeforeEach
    void onlyAgainstAws() {
        // Segunda barrera: si alguien incluye el tag por error contra LocalStack, se salta en vez de mentir
        assumeFalse(ApiEnvironment.isLocalStack(), "El SLA de latencia solo se mide contra AWS real");
    }

    @Test
    @DisplayName("GET en caliente responde bajo el SLA (el primer request absorbe el cold start)")
    void warmGetWithinSla() {
        String id = PolicyClient.createAndGetId(aPolicy().build()); // calienta la Lambda

        PolicyClient.get(id).then()
                .statusCode(200)
                .time(lessThan(WARM_LATENCY_SLA_MS), TimeUnit.MILLISECONDS);
    }
}
