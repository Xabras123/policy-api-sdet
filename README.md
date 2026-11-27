# policy-api-sdet

API REST serverless para el CRUD de pólizas de seguro, construida como proyecto de portafolio **SDET (Java + AWS)**.

```
Cliente ──► API Gateway (REST, proxy) ──► Lambda (Java 21, arm64) ──► DynamoDB
```

## Módulos

| Ruta | Contenido |
|------|-----------|
| `app/` | Código de la Lambda y pruebas unitarias (JUnit 5 + Mockito) |
| `api-tests/` | Pruebas de API caja negra (RestAssured, JSON Schema, Allure) contra LocalStack o AWS |
| `infra/` | Terraform: módulo `policy-api`, entornos `local` (LocalStack) y `ephemeral` (AWS) |
| `.github/workflows/` | `ci.yml` (en cada push) y `ephemeral-e2e.yml` (manual) |

## Requisitos

- JDK 21, Maven 3.9+
- Docker (para LocalStack y Testcontainers)
- Terraform 1.6+ y `tflocal` (`pip install terraform-local`) para el entorno local

## Build y pruebas

```bash
mvn -B test -pl app                  # solo unitarias (rápido, sin Docker)
mvn -B verify                        # todo: unitarias + integración + API (requiere Docker y tflocal)
API_BASE_URL=https://... mvn -B test -pl api-tests   # pruebas de API contra un entorno ya desplegado
```

### Cómo funcionan las pruebas de API

- Sin `API_BASE_URL`, una extensión JUnit (`@ApiTest`) levanta LocalStack con Testcontainers **una vez por
  ejecución** y despliega el Terraform real de `infra/envs/local` con `tflocal` (en un workspace propio).
  Así se prueba también la infraestructura, no un mock de ella.
- Con `API_BASE_URL`, la misma suite corre contra cualquier entorno (p. ej. el efímero en AWS).
- Cubren CRUD positivo, negativos (400 de negocio y de body mal formado, 404, 405) y contrato
  (JSON Schema estricto con `additionalProperties: false`, headers y SLA de latencia en caliente).
- Los datos son únicos por prueba (titular y fecha aleatorios) y nunca se asume que la tabla está vacía.
- En LocalStack el Scan pagina de a 5 ítems (`scan_page_size`), así las pruebas de listado recorren varias páginas.
- `@AwsOnly` (SLA de latencia) queda fuera por defecto; se incluye con `-Dapi.excludedGroups=`.

## Reglas de negocio

| # | Regla | Respuesta | Dónde se aplica |
|---|-------|-----------|-----------------|
| 1 | Al crear, el **estado lo calcula el servidor**: `startDate` hoy o en el pasado → `ACTIVE`; futura → `PENDING`. "Hoy" se evalúa en **UTC**. Si el cliente envía `status` | `400` | `PolicyValidator.validateCreate`, `PolicyService.create` |
| 2 | **Sin duplicados**: no puede haber dos pólizas con el mismo titular, tipo y `startDate`. El titular se compara normalizado (Unicode NFC, espacios colapsados, sin distinguir mayúsculas; las tildes **sí** cuentan) | `409` | `Policy.businessKey`, transacción en `DynamoPolicyRepository` |
| 3 | Una póliza **`CANCELLED` o `EXPIRED` no se puede actualizar** (tampoco reabrir) | `409` | `PolicyService.update` + bloqueo optimista |

Otras reglas de validación (todas `400`, se devuelven juntas): `holderName` obligatorio, de 1 a 100 caracteres
contados como *code points* (un emoji cuenta 1); `premium` > 0 con máximo 2 decimales (siempre se responde con 2);
`endDate` posterior a `startDate`; JSON estricto (campos desconocidos, enums o fechas inválidas son error).

En el `PUT` sí se acepta `status` (es la forma de cancelar); si se omite, se conserva el actual.

**Cómo se garantiza la regla 2 sin carreras.** DynamoDB no tiene índices únicos, así que cada póliza reserva su
clave de negocio en una segunda tabla (`policy-keys`) **en la misma transacción** (`TransactWriteItems` con
`attribute_not_exists`). Un "consultar y luego guardar" dejaría pasar dos POST simultáneos.

**Cómo se protege la regla 3 ante carreras.** El `PUT` solo se aplica si `updatedAt` sigue siendo el que se leyó
(bloqueo optimista). Si otro request canceló la póliza entretanto, el segundo recibe `409` en vez de pisarla.

**Limitación conocida.** El estado no se recalcula con el paso del tiempo: una póliza `PENDING` sigue así cuando
llega su `startDate`, y nada la pasa a `EXPIRED` al vencer. Lo natural sería un job programado
(EventBridge + Lambda) o calcular el estado al leer; queda fuera del alcance.

## Correr el stack completo en LocalStack

```bash
mvn -B -pl app package -DskipTests
docker compose up -d --wait
cd infra/envs/local && tflocal init && tflocal apply -auto-approve
curl "$(terraform output -raw base_url)/policies"
tflocal destroy -auto-approve && cd ../../.. && docker compose down -v
```

> Se usa API Gateway **REST (v1)** y no HTTP API (v2) porque LocalStack Community no implementa v2:
> mismo gateway en local y en AWS, así lo que se prueba es lo que se despliega.

## CI (GitHub Actions)

[`ci.yml`](.github/workflows/ci.yml) corre en cada push y pull request:

```
 ┌─ unit: build + unitarias (sin Docker, ~1 min) ─┐
 │                                                 ├──► api: integración + API en LocalStack ──► Allure
 └─ iac: terraform fmt/validate + checkov ─────────┘
```

- `unit` e `iac` corren en paralelo como gates rápidos; `api` (el job caro) solo arranca si ambos pasan.
- Acciones fijadas por **SHA de commit** y herramientas por versión exacta (Terraform, checkov, tflocal);
  el CLI de Allure se descarga con **checksum SHA-256** verificado.
- `GITHUB_TOKEN` con `contents: read` y `concurrency` que cancela la ejecución anterior de la misma rama.
- Artifacts: **`allure-report`** (un solo `index.html` autocontenido con unitarias, integración y API) y,
  si algo falla, los XML crudos de Surefire/Failsafe. El job summary muestra una tabla por suite.

### checkov

Se escanea el módulo `infra/modules/policy-api` con sus defaults, que es lo que se despliega en AWS
(`infra/envs/local` queda fuera: solo existe para LocalStack). Resultado: 53 checks OK, 0 fallidos, 16 excepciones.
Cada excepción está **justificada inline** (`#checkov:skip=...`) junto al recurso; las principales:

| Check | Por qué no aplica aquí |
|---|---|
| Sin autenticación (CKV_AWS_59) | Alcance del portafolio; Cognito/IAM es la siguiente mejora |
| WAF, mTLS, caché | Costo / no aplica a una API pública / la caché serviría datos viejos en un CRUD |
| DLQ en la Lambda | La invocación es síncrona: el error vuelve al cliente |
| Lambda en VPC | Solo habla con DynamoDB vía IAM; la VPC agrega cold start y costo |
| CMK de KMS | Cifrado en reposo ya activo con clave de AWS; CMK solo si compliance lo exige |

Hallazgos que sí se corrigieron: `create_before_destroy` en la REST API, logs de ejecución del stage (nivel ERROR)
y retención de logs de 1 año por defecto (los entornos local/efímero la bajan explícitamente).

## Estado

- [x] Paso 1: esqueleto multi-módulo
- [x] Paso 2: dominio y pruebas unitarias
- [x] Paso 3: repositorio DynamoDB e integración con LocalStack
- [x] Paso 4: Terraform
- [x] Paso 5: pruebas de API
- [x] Paso 6: CI con Allure
- [ ] Paso 7: entorno efímero en AWS
