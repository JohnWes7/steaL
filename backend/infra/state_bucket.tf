# 放 Terraform state 的私有 bucket（versions.tf 的 backend "s3" 用它），Mac 和 Windows 共用同一份 state。
# Private bucket for the Terraform state (used by backend "s3" in versions.tf), shared by the Mac and Windows.
#
# 它由这份 state 自己管：第一次是先用本地 state 建出它，再 terraform init -migrate-state 挪进来。
# state 里有 DeepSeek key 明文（Lambda 环境变量），所以不公开、加密、开版本控制，并防止被 destroy。
# This state manages its own bucket: it was first created with local state, then moved in with
# terraform init -migrate-state. The state holds the DeepSeek key in plain text (a Lambda environment variable),
# so the bucket is private, encrypted, versioned and protected from destroy.

resource "aws_s3_bucket" "terraform_state" {
  bucket = "steal-tfstate-${data.aws_caller_identity.current.account_id}"

  # 删了它就丢了所有资源的记录；真要删先手动去掉这一行。
  # Deleting it loses the record of every resource; remove this line by hand first if you really mean it.
  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_s3_bucket_public_access_block" "terraform_state" {
  bucket = aws_s3_bucket.terraform_state.id

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_ownership_controls" "terraform_state" {
  bucket = aws_s3_bucket.terraform_state.id

  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "terraform_state" {
  bucket = aws_s3_bucket.terraform_state.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

# 官方强烈建议开：state 被写坏或误删时可以找回旧版本。
# Strongly recommended by HashiCorp: old versions can be restored if the state is corrupted or deleted.
resource "aws_s3_bucket_versioning" "terraform_state" {
  bucket = aws_s3_bucket.terraform_state.id

  versioning_configuration {
    status = "Enabled"
  }
}

# 每次 apply 都会留一个旧版本，留 90 天够回滚了。
# Every apply leaves an old version; 90 days is enough for rollbacks.
resource "aws_s3_bucket_lifecycle_configuration" "terraform_state" {
  bucket = aws_s3_bucket.terraform_state.id

  rule {
    id     = "expire-old-state-versions"
    status = "Enabled"

    filter {}

    noncurrent_version_expiration {
      noncurrent_days = 90
    }
  }

  depends_on = [aws_s3_bucket_versioning.terraform_state]
}
