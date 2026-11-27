resource "aws_cloudwatch_log_group" "lambda" {
  #checkov:skip=CKV_AWS_158:Logs cifrados por CloudWatch con clave de AWS; la app no registra datos personales
  name              = "/aws/lambda/${var.name_prefix}-handler"
  retention_in_days = var.log_retention_days
  tags              = local.tags
}

resource "aws_lambda_function" "handler" {
  #checkov:skip=CKV_AWS_116:Invocación síncrona desde API Gateway: el error vuelve al cliente; una DLQ solo aplica a invocaciones asíncronas
  #checkov:skip=CKV_AWS_117:Solo habla con DynamoDB por su endpoint público con IAM; una VPC agrega cold start y costo de endpoints/NAT sin beneficio aquí
  #checkov:skip=CKV_AWS_173:Las variables de entorno no contienen secretos (nombres de tablas y flags de JVM)
  #checkov:skip=CKV_AWS_272:Code signing requiere un perfil de AWS Signer; el artefacto lo construye y despliega el mismo pipeline
  function_name = "${var.name_prefix}-handler"
  role          = aws_iam_role.lambda.arn
  runtime       = "java21"
  architectures = ["arm64"] # Graviton: ~20% más barato por GB-s
  handler       = "dev.sdet.policy.handler.PolicyHandler::handleRequest"

  filename         = var.lambda_jar_path
  source_code_hash = filebase64sha256(var.lambda_jar_path)

  memory_size                    = var.lambda_memory_mb
  timeout                        = var.lambda_timeout_s
  reserved_concurrent_executions = var.reserved_concurrency

  environment {
    variables = {
      TABLE_NAME      = aws_dynamodb_table.policies.name
      KEYS_TABLE_NAME = aws_dynamodb_table.policy_keys.name
      SCAN_PAGE_SIZE  = tostring(var.scan_page_size)
      # Arranque más rápido: compilación C1 únicamente, suficiente para invocaciones cortas
      JAVA_TOOL_OPTIONS = "-XX:+TieredCompilation -XX:TieredStopAtLevel=1"
    }
  }

  tracing_config {
    mode = var.enable_tracing ? "Active" : "PassThrough"
  }

  tags = local.tags

  # El log group debe existir antes para que la Lambda no lo cree sin retención
  depends_on = [aws_cloudwatch_log_group.lambda, aws_iam_role_policy.lambda]
}
