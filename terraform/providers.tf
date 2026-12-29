provider "aws" {
  region = var.aws_region

  # Credentials come from your environment / AWS CLI profile.
  # NEVER hardcode access keys here.
  #   aws configure            (local laptop)
  #   or OIDC role in CI       (GitHub Actions — see README)

  default_tags {
    tags = {
      Project     = var.project_name
      Environment = var.environment
      ManagedBy   = "terraform"
      Owner       = "jinesh-kumar-behera"
    }
  }
}
