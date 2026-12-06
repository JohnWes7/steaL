# Terraform 与 provider 版本。.terraform.lock.hcl 要提交（锁住 provider 的精确版本）。
# Terraform and provider versions. Commit .terraform.lock.hcl (it pins exact provider versions).

terraform {
  # 1.11 起 S3 backend 的 use_lockfile 可用、DynamoDB 锁弃用。
  # use_lockfile for the S3 backend is available from 1.11, where DynamoDB locking is deprecated.
  required_version = ">= 1.11"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.71"
    }
    archive = {
      source  = "hashicorp/archive"
      version = "~> 2.8"
    }
  }
}
