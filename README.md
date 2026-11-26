# policy-api-sdet

API REST serverless para el CRUD de pólizas de seguro, construida como proyecto de portafolio **SDET (Java + AWS)**.

```
Cliente ──► API Gateway (HTTP API) ──► Lambda (Java 21) ──► DynamoDB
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
- Terraform 1.6+ (los pasos de infra)

## Build y pruebas

```bash
mvn -B test      # solo unitarias (rápido, sin Docker)
mvn -B verify    # unitarias + integración (*IT) con LocalStack vía Testcontainers; requiere Docker
```

## Estado

- [x] Paso 1: esqueleto multi-módulo
- [x] Paso 2: dominio y pruebas unitarias
- [x] Paso 3: repositorio DynamoDB e integración con LocalStack
- [ ] Paso 4: Terraform
- [ ] Paso 5: pruebas de API
- [ ] Paso 6: CI con Allure
- [ ] Paso 7: entorno efímero en AWS
