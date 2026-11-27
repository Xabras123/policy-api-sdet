locals {
  tags = merge({
    Project   = "policy-api-sdet"
    ManagedBy = "terraform"
    Env       = var.name_prefix
  }, var.tags)
}
