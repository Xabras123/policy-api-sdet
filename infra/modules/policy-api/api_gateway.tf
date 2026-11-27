# REST API (v1) con integración proxy: LocalStack Community no soporta HTTP API (v2),
# y usar el mismo gateway en local y en AWS garantiza que se prueba lo que se despliega.
resource "aws_api_gateway_rest_api" "this" {
  name = "${var.name_prefix}-api"

  endpoint_configuration {
    types = ["REGIONAL"]
  }

  tags = local.tags
}

resource "aws_api_gateway_resource" "policies" {
  rest_api_id = aws_api_gateway_rest_api.this.id
  parent_id   = aws_api_gateway_rest_api.this.root_resource_id
  path_part   = "policies"
}

resource "aws_api_gateway_resource" "policy" {
  rest_api_id = aws_api_gateway_rest_api.this.id
  parent_id   = aws_api_gateway_resource.policies.id
  path_part   = "{id}"
}

# ANY en ambos recursos: el enrutamiento (y los 405) vive en un solo lugar, el handler,
# así las pruebas unitarias y las de API ven el mismo comportamiento.
locals {
  api_resources = {
    collection = aws_api_gateway_resource.policies.id
    item       = aws_api_gateway_resource.policy.id
  }
}

resource "aws_api_gateway_method" "any" {
  for_each      = local.api_resources
  rest_api_id   = aws_api_gateway_rest_api.this.id
  resource_id   = each.value
  http_method   = "ANY"
  authorization = "NONE" # alcance del portafolio; Cognito/IAM queda como mejora
}

resource "aws_api_gateway_integration" "lambda" {
  for_each                = local.api_resources
  rest_api_id             = aws_api_gateway_rest_api.this.id
  resource_id             = each.value
  http_method             = aws_api_gateway_method.any[each.key].http_method
  type                    = "AWS_PROXY"
  integration_http_method = "POST" # Lambda siempre se invoca con POST
  uri                     = aws_lambda_function.handler.invoke_arn
}

resource "aws_api_gateway_deployment" "this" {
  rest_api_id = aws_api_gateway_rest_api.this.id

  # Redespliega cuando cambia la forma de la API
  triggers = {
    redeploy = sha1(jsonencode([
      aws_api_gateway_resource.policies,
      aws_api_gateway_resource.policy,
      aws_api_gateway_method.any,
      aws_api_gateway_integration.lambda,
    ]))
  }

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_cloudwatch_log_group" "api_access" {
  count             = var.enable_access_logs ? 1 : 0
  name              = "/aws/apigateway/${var.name_prefix}-api"
  retention_in_days = var.log_retention_days
  tags              = local.tags
}

resource "aws_api_gateway_stage" "this" {
  rest_api_id          = aws_api_gateway_rest_api.this.id
  deployment_id        = aws_api_gateway_deployment.this.id
  stage_name           = var.stage_name
  xray_tracing_enabled = var.enable_tracing

  dynamic "access_log_settings" {
    for_each = var.enable_access_logs ? [1] : []
    content {
      destination_arn = aws_cloudwatch_log_group.api_access[0].arn
      format = jsonencode({
        requestId   = "$context.requestId"
        ip          = "$context.identity.sourceIp"
        method      = "$context.httpMethod"
        path        = "$context.resourcePath"
        status      = "$context.status"
        latencyMs   = "$context.responseLatency"
        integration = "$context.integrationStatus"
      })
    }
  }

  tags = local.tags
}

resource "aws_api_gateway_method_settings" "all" {
  rest_api_id = aws_api_gateway_rest_api.this.id
  stage_name  = aws_api_gateway_stage.this.stage_name
  method_path = "*/*"

  settings {
    throttling_rate_limit  = var.throttling_rate_limit
    throttling_burst_limit = var.throttling_burst_limit
    metrics_enabled        = true
  }
}

# Solo este API (cualquier stage, método y ruta) puede invocar la función
resource "aws_lambda_permission" "api_gateway" {
  statement_id  = "AllowApiGatewayInvoke"
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.handler.function_name
  principal     = "apigateway.amazonaws.com"
  source_arn    = "${aws_api_gateway_rest_api.this.execution_arn}/*"
}
