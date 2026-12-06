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
