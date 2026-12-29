# ---------------------------------------------------------------------------
# Production-Ready E-Commerce Deployment on AWS EKS
#
# This root module wires together:
#   vpc.tf  - VPC, public/private subnets across 2 AZs, IGW, NAT gateway
#   eks.tf  - EKS control plane + managed node group + IAM roles
#   ecr.tf  - One ECR repository per microservice (scan-on-push enabled)
#
# Everything is plain aws_* resources (no external modules) so the whole
# stack is readable top-to-bottom — good for learning and interviews.
#
# COST WARNING: EKS control plane + NAT gateway + EC2 nodes bill HOURLY
# whether you use them or not. Run `terraform destroy` when done.
# See the cost section in ../README.md.
# ---------------------------------------------------------------------------

locals {
  name_prefix = "${var.project_name}-${var.environment}"
}

data "aws_availability_zones" "available" {
  state = "available"
}

data "aws_caller_identity" "current" {}
