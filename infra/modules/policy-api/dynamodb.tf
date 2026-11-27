resource "aws_dynamodb_table" "policies" {
  name         = "${var.name_prefix}-policies"
  billing_mode = "PAY_PER_REQUEST" # sin capacidad que dimensionar; se paga por uso
  hash_key     = "policyId"

  attribute {
    name = "policyId"
    type = "S"
  }

  server_side_encryption {
    enabled = true
  }

  point_in_time_recovery {
    enabled = var.point_in_time_recovery
  }

  tags = local.tags
}

# Regla 2 (sin duplicados): una fila por clave de negocio, escrita en la misma transacción que la póliza
resource "aws_dynamodb_table" "policy_keys" {
  name         = "${var.name_prefix}-policy-keys"
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "businessKey"

  attribute {
    name = "businessKey"
    type = "S"
  }

  server_side_encryption {
    enabled = true
  }

  point_in_time_recovery {
    enabled = var.point_in_time_recovery
  }

  tags = local.tags
}
