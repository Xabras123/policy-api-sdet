output "invoke_url" {
  description = "URL base del stage en AWS (en LocalStack usar la salida del entorno local)."
  value       = aws_api_gateway_stage.this.invoke_url
}

output "rest_api_id" {
  value = aws_api_gateway_rest_api.this.id
}

output "stage_name" {
  value = aws_api_gateway_stage.this.stage_name
}

output "table_name" {
  value = aws_dynamodb_table.policies.name
}

output "keys_table_name" {
  value = aws_dynamodb_table.policy_keys.name
}

output "function_name" {
  value = aws_lambda_function.handler.function_name
}
