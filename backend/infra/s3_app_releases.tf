# 发版 bucket：app-releases/latest.json（App 检查更新的后端兜底）与各版本的 APK（国内镜像）。
# 发版 workflow 经 GitHub OIDC 写入（iam_github_oidc.tf），CloudFront 经 OAC 只读 *.apk（cloudfront_app_releases.tf），
# steal-app-version-api 只读 latest.json（lambda_app_version_api.tf）。
# Release bucket: app-releases/latest.json (the backend fallback of the app's update check) and each version's APK
# (the mirror for mainland China). The release workflow writes through GitHub OIDC (iam_github_oidc.tf), CloudFront reads
# only *.apk through OAC (cloudfront_app_releases.tf), and steal-app-version-api reads only latest.json (lambda_app_version_api.tf).

locals {
  # 和活动数据 bucket 分开：这个要让 CloudFront 读，活动数据全私有，权限各管各的。
  # Separate from the event data bucket: this one is read by CloudFront while event data stays fully private, so each
  # keeps its own permissions.
  releases_bucket_name = "steal-app-releases-${data.aws_caller_identity.current.account_id}"
  releases_prefix      = "app-releases/"
}

resource "aws_s3_bucket" "releases" {
  bucket = local.releases_bucket_name
}

# 公开下载只走 CloudFront（OAC 签名请求不算公开访问），bucket 本身一直拦截公开访问。
# Public downloads go through CloudFront only (OAC-signed requests are not public access), so the bucket itself always
# blocks public access.
resource "aws_s3_bucket_public_access_block" "releases" {
  bucket = aws_s3_bucket.releases.id

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_ownership_controls" "releases" {
  bucket = aws_s3_bucket.releases.id

  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "releases" {
  bucket = aws_s3_bucket.releases.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

# 不开 Versioning：每个版本的 APK 按名字（steaL-x.y.z.apk）一直留着；latest.json 和 steaL-latest.apk 写坏了，
# 重跑发版 job 就会重新写一份，不需要旧版本。
# No versioning: every version's APK stays under its own name (steaL-x.y.z.apk), and a bad latest.json or
# steaL-latest.apk is rewritten by rerunning the release job, so old versions are not needed.
