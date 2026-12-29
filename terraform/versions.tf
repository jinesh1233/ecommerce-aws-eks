terraform {
  required_version = ">= 1.6.0"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.0"
    }
  }

  # Remote state (recommended for real use — create the bucket + DynamoDB
  # table first, then uncomment and fill in YOUR values):
  #
  # backend "s3" {
  #   bucket         = "CHANGE_ME-your-terraform-state-bucket"
  #   key            = "ecommerce-aws-eks/terraform.tfstate"
  #   region         = "ap-south-1"
  #   dynamodb_table = "CHANGE_ME-terraform-locks"
  #   encrypt        = true
  # }
}
