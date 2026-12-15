terraform {
  # 1.11: atrybuty write-only (hasło bazy panelu nie trafia do stanu, admin_ec2.tf).
  required_version = ">= 1.11, < 2.0"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.0"
    }
    random = {
      source  = "hashicorp/random"
      version = "~> 3.7"
    }
  }

  # Bucket utworzony w infra/terraform/bootstrap (ADR-0008).
  backend "s3" {
    bucket       = "ai-text-detector-tfstate-366366122547-eu-north-1"
    key          = "envs/dev/terraform.tfstate"
    region       = "eu-north-1"
    encrypt      = true
    use_lockfile = true
  }
}

provider "aws" {
  region = var.region

  default_tags {
    tags = {
      Project     = var.project
      Environment = "dev"
      ManagedBy   = "terraform"
    }
  }
}

data "aws_caller_identity" "current" {}
