variable "aws_region" {
  description = "AWS region to deploy into (Mumbai by default — closest to India, low latency)"
  type        = string
  default     = "ap-south-1"
}

variable "project_name" {
  description = "Short project name used as a prefix for resources"
  type        = string
  default     = "ecommerce"
}

variable "environment" {
  description = "Environment name (dev / staging / prod)"
  type        = string
  default     = "dev"
}

variable "cluster_name" {
  description = "EKS cluster name"
  type        = string
  default     = "ecommerce-eks"
}

variable "cluster_version" {
  description = "Kubernetes version for EKS (check AWS docs for the latest supported version before applying)"
  type        = string
  default     = "1.30"
}

variable "vpc_cidr" {
  description = "CIDR block for the VPC"
  type        = string
  default     = "10.0.0.0/16"
}

variable "az_count" {
  description = "Number of Availability Zones to spread subnets across (EKS requires at least 2)"
  type        = number
  default     = 2
}

variable "single_nat_gateway" {
  description = <<-EOT
    true  = ONE NAT gateway shared by all private subnets (cheaper — good for a demo;
            if that AZ fails, private-subnet egress fails with it)
    false = one NAT gateway per AZ (production-grade, but each NAT gateway
            costs ~USD 32/month + data processing — see cost warning in README)
  EOT
  type        = bool
  default     = true
}

variable "node_instance_types" {
  description = "EC2 instance types for the EKS managed node group"
  type        = list(string)
  default     = ["t3.medium"]
}

variable "node_desired_size" {
  description = "Desired number of worker nodes"
  type        = number
  default     = 2
}

variable "node_min_size" {
  description = "Minimum number of worker nodes"
  type        = number
  default     = 1
}

variable "node_max_size" {
  description = "Maximum number of worker nodes"
  type        = number
  default     = 3
}

variable "services" {
  description = "Microservices that each get their own ECR repository"
  type        = list(string)
  default     = ["ui", "cart", "orders", "catalog", "checkout"]
}
