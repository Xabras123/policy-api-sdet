variable "name_prefix" {
  description = "Prefijo de todos los recursos, p. ej. policy-api-local o policy-api-e2e-1234."
  type        = string

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{2,40}$", var.name_prefix))
    error_message = "name_prefix debe ser minúsculas, dígitos o guiones (3-41 caracteres)."
  }
}

variable "lambda_jar_path" {
  description = "Ruta al fat jar generado por `mvn package` (app/target/policy-lambda.jar)."
  type        = string
}

variable "lambda_memory_mb" {
  description = "Memoria de la Lambda; en Java también escala CPU, lo que reduce el cold start."
  type        = number
  default     = 1024
}

variable "lambda_timeout_s" {
  description = "Timeout de la Lambda en segundos (API Gateway corta a los 29 s)."
  type        = number
  default     = 15
}

variable "reserved_concurrency" {
  description = "Concurrencia reservada: tope de costo y protección de DynamoDB ante picos."
  type        = number
  default     = 10
}

variable "scan_page_size" {
  description = "Ítems por página del Scan. En local se baja para forzar la paginación en las pruebas."
  type        = number
  default     = 100
}

variable "log_retention_days" {
  description = "Retención de logs. Default seguro (1 año); los entornos efímeros/locales la bajan explícitamente."
  type        = number
  default     = 365
}

variable "enable_tracing" {
  description = "Activa X-Ray en la Lambda y en el stage."
  type        = bool
  default     = true
}

variable "enable_access_logs" {
  description = "Logs de acceso y de ejecución (nivel ERROR) del stage. En AWS requiere el rol de CloudWatch de la cuenta de API Gateway."
  type        = bool
  default     = true
}

variable "point_in_time_recovery" {
  description = "PITR de la tabla. Se puede apagar en entornos efímeros para acelerar el destroy."
  type        = bool
  default     = true
}

variable "stage_name" {
  description = "Nombre del stage de API Gateway."
  type        = string
  default     = "v1"
}

variable "throttling_rate_limit" {
  description = "Requests por segundo sostenidos permitidos en el stage."
  type        = number
  default     = 50
}

variable "throttling_burst_limit" {
  description = "Ráfaga máxima de requests en el stage."
  type        = number
  default     = 100
}

variable "tags" {
  description = "Tags adicionales para todos los recursos."
  type        = map(string)
  default     = {}
}
