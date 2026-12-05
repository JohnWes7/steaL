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

  # state 放 S3（bucket 见 state_bucket.tf），Mac 和 Windows 共用；里面有 DeepSeek key 明文，所以加密。
  # use_lockfile 在 S3 里放一个 .tflock 锁文件，两台机器不会同时 apply。
  # backend 块不能用变量，bucket 名和 profile 只能写死。
  # State lives in S3 (bucket in state_bucket.tf), shared by the Mac and Windows; it holds the DeepSeek key in
  # plain text, hence encryption. use_lockfile keeps a .tflock file in S3 so two machines never apply at once.
  # Backend blocks cannot use variables, so the bucket name and profile are written out.
  backend "s3" {
    bucket       = "steal-tfstate-337173663683"
    key          = "backend/terraform.tfstate"
    region       = "ap-east-1"
    profile      = "steal"
    encrypt      = true
    use_lockfile = true
  }
}

provider "aws" {
  region  = var.region
  profile = var.aws_profile

  # 所有资源统一打标签，账单里能按项目筛选。
  # Tag every resource so billing can be filtered by project.
  default_tags {
    tags = {
      Project   = "steal"
      ManagedBy = "terraform"
    }
  }
}
