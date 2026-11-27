package dev.sdet.policy.api.support;

import io.restassured.RestAssured;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.testcontainers.containers.localstack.LocalStackContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Resuelve contra qué entorno corren las pruebas, una sola vez por ejecución:
 * <ul>
 *   <li>Si existe {@code API_BASE_URL} (variable o propiedad): se usa tal cual (AWS efímero, otro entorno).</li>
 *   <li>Si no: levanta LocalStack con Testcontainers y despliega el Terraform real de
 *       {@code infra/envs/local} con tflocal, así también se prueba la infraestructura.</li>
 * </ul>
 */
public class ApiEnvironment implements BeforeAllCallback {

    private static final String BASE_URL_KEY = "API_BASE_URL";
    private static final Object LOCK = new Object();
    private static volatile String baseUrl;

    @Override
    public void beforeAll(ExtensionContext context) {
        synchronized (LOCK) {
            if (baseUrl == null) {
                String configured = setting(BASE_URL_KEY, null);
                baseUrl = configured != null ? stripSlash(configured) : deployToLocalStack(context);
                System.out.println("[api-tests] Base URL: " + baseUrl);
            }
        }
        RestAssured.baseURI = baseUrl;
    }

    public static String baseUrl() {
        return baseUrl;
    }

    /** true si las pruebas corren contra LocalStack (desplegado aquí o pasado por API_BASE_URL). */
    public static boolean isLocalStack() {
        return baseUrl != null && (baseUrl.contains("/_user_request_") || baseUrl.contains("localhost.localstack"));
    }

    private static String deployToLocalStack(ExtensionContext context) {
        Path repoRoot = Path.of(setting("repo.root", "..")).toAbsolutePath().normalize();
        Path jar = repoRoot.resolve("app/target/policy-lambda.jar");
        if (!Files.exists(jar)) {
            throw new IllegalStateException("Lambda jar not found at " + jar
                    + ". Run `mvn -pl app package` first (or `mvn verify` from the root).");
        }

        LocalStackContainer localstack = new LocalStackContainer(
                DockerImageName.parse(setting("localstack.image", "localstack/localstack:4.0.3")))
                .withServices(LocalStackContainer.EnabledService.named("dynamodb"),
                        LocalStackContainer.EnabledService.named("lambda"),
                        LocalStackContainer.EnabledService.named("apigateway"),
                        LocalStackContainer.EnabledService.named("iam"),
                        LocalStackContainer.EnabledService.named("logs"),
                        LocalStackContainer.EnabledService.named("sts"),
                        LocalStackContainer.EnabledService.named("kms"))
                // Testcontainers ya monta el socket de Docker, que la Lambda necesita para correr en un contenedor hermano
                .withEnv("LAMBDA_RUNTIME_ENVIRONMENT_TIMEOUT", "60")
                // La Lambda es arm64 (Graviton en AWS); en un runner x86 LocalStack la emularía y no arrancaría.
                // Se usa la arquitectura del host solo en local: en AWS sigue siendo arm64.
                .withEnv("LAMBDA_IGNORE_ARCHITECTURE", "1");
        localstack.start();
        // Se detiene al final de toda la ejecución, no de cada clase; antes guarda sus logs para depurar en CI
        context.getRoot().getStore(ExtensionContext.Namespace.GLOBAL)
                .put("localstack", (ExtensionContext.Store.CloseableResource) () -> {
                    saveLogs(localstack);
                    localstack.stop();
                });

        String endpoint = localstack.getEndpoint().toString();
        Path envDir = repoRoot.resolve("infra/envs/local");
        Map<String, String> env = Map.of(
                "AWS_ENDPOINT_URL", endpoint,
                "AWS_ACCESS_KEY_ID", "test",
                "AWS_SECRET_ACCESS_KEY", "test",
                "AWS_DEFAULT_REGION", localstack.getRegion(),
                // Workspace propio: no pisa el estado del desarrollador en infra/envs/local
                "TF_WORKSPACE", "apitest-" + localstack.getMappedPort(4566),
                "TF_IN_AUTOMATION", "1");
        String tflocal = setting("tflocal.cmd", "tflocal");
        Duration timeout = Duration.ofMinutes(5);

        CommandRunner.run(envDir, env, timeout, List.of(tflocal, "init", "-input=false", "-no-color"));
        CommandRunner.run(envDir, env, timeout, List.of(tflocal, "apply", "-auto-approve", "-input=false",
                "-no-color", "-var", "localstack_url=" + endpoint.replaceAll("/$", "")));
        String url = CommandRunner.run(envDir, env, timeout, List.of(tflocal, "output", "-raw", "base_url"));
        // tflocal imprime avisos antes de la salida; la URL es la última línea
        String[] lines = url.strip().split("\\R");
        return stripSlash(lines[lines.length - 1].strip());
    }

    /** Logs de LocalStack (incluye los de la Lambda) en target/: el CI los publica si algo falla. */
    private static void saveLogs(LocalStackContainer localstack) {
        try {
            Path target = Path.of("target");
            Files.createDirectories(target);
            Files.writeString(target.resolve("localstack.log"), localstack.getLogs());
        } catch (Exception e) {
            System.err.println("[api-tests] Could not save LocalStack logs: " + e);
        }
    }

    private static String setting(String key, String fallback) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) {
            value = System.getenv(key);
        }
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String stripSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
