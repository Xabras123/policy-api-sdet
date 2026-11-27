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
