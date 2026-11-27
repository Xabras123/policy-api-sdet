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
- Los datos son únicos por prueba y nunca se asume que la tabla está vacía.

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

## Estado

- [x] Paso 1: esqueleto multi-módulo
- [x] Paso 2: dominio y pruebas unitarias
- [x] Paso 3: repositorio DynamoDB e integración con LocalStack
- [x] Paso 4: Terraform
- [x] Paso 5: pruebas de API
- [ ] Paso 6: CI con Allure
- [ ] Paso 7: entorno efímero en AWS
