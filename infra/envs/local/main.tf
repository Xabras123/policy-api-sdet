# Entorno local sobre LocalStack. Se ejecuta con `tflocal`, que inyecta los endpoints
# de LocalStack en el provider: este archivo es idéntico a lo que iría contra AWS.
terraform {
  required_version = ">= 1.6"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.80"
    }
  }
}

variable "localstack_url" {
  description = "URL de LocalStack; las pruebas de API la pasan con el puerto dinámico de Testcontainers."
  type        = string
  default     = "http://localhost:4566"
}

provider "aws" {
  region = "us-east-1"
}

module "policy_api" {
  source = "../../modules/policy-api"

  name_prefix     = "policy-api-local"
  lambda_jar_path = "${path.root}/../../../app/target/policy-lambda.jar"

  # Ajustes solo para LocalStack: X-Ray y logs de acceso no aportan en local
  enable_tracing         = false
  enable_access_logs     = false
  point_in_time_recovery = false
  log_retention_days     = 7

  # Página pequeña para que las pruebas de API recorran varias páginas del Scan
  scan_page_size = 5
}

output "base_url" {
  description = "URL base para RestAssured contra LocalStack."
  value       = "${var.localstack_url}/restapis/${module.policy_api.rest_api_id}/${module.policy_api.stage_name}/_user_request_"
}

output "table_name" {
  value = module.policy_api.table_name
}
