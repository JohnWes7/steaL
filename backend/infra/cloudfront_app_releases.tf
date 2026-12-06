# CloudFront：国内镜像下载 APK（https://<分配的域名>/app-releases/steaL-x.y.z.apk）。
# bucket 保持私有，CloudFront 经 OAC（Origin Access Control）带签名去读；bucket policy 只放行这一个 distribution
# 读 app-releases/*.apk，latest.json 只能经接口拿（lambda_app_version_api.tf）。
# 包月 Free 套餐和它要求的 WAF web ACL 在 cloudfront_free_plan.tf。
# CloudFront: the mainland China mirror for APK downloads (https://<assigned domain>/app-releases/steaL-x.y.z.apk).
# The bucket stays private and CloudFront reads it with signed requests through OAC (Origin Access Control); the bucket
# policy lets only this distribution read app-releases/*.apk, so latest.json is only reachable through the API
# (lambda_app_version_api.tf). The flat-rate Free plan and the WAF web ACL it requires are in cloudfront_free_plan.tf.

locals {
  releases_origin_id = "app-releases-s3"
}

# AWS 托管的缓存策略：不把查询串、header、cookie 算进缓存键，按源站的 Cache-Control 缓存（没有时默认 1 天）。
# Free 套餐不接受旧的 forwarded_values 写法，要用缓存策略。
# 每个版本的 APK 名字不同、内容不变，缓存多久都行；steaL-latest.apk 会被覆盖，发版 workflow 上传它时要带短的
# Cache-Control，不然 CloudFront 可能还发一天旧包。
# The AWS managed cache policy: query strings, headers and cookies stay out of the cache key, and objects are cached
# by the origin's Cache-Control (one day when there is none). The Free plan rejects the legacy forwarded_values form,
# so a cache policy is required.
# Each version's APK has its own name and never changes, so any cache time works; steaL-latest.apk is overwritten,
# so the release workflow must upload it with a short Cache-Control, or CloudFront may serve the old one for a day.
data "aws_cloudfront_cache_policy" "caching_optimized" {
  name = "Managed-CachingOptimized"
}

resource "aws_cloudfront_origin_access_control" "releases" {
  name                              = "steal-app-releases"
  description                       = "Signed reads of the steaL release bucket."
  origin_access_control_origin_type = "s3"
  signing_behavior                  = "always"
  signing_protocol                  = "sigv4"
}

resource "aws_cloudfront_distribution" "releases" {
  enabled         = true
  comment         = "steaL APK downloads (app-releases/*.apk)."
  is_ipv6_enabled = true
  http_version    = "http2and3"

  # 用全部边缘节点（含香港等离国内近的）；Free 套餐不按价格等级收费。
  # Use every edge location (including Hong Kong and others close to mainland China); the Free plan does not charge
  # by price class.
  price_class = "PriceClass_All"

  # Free 套餐要求挂的 web ACL（cloudfront_free_plan.tf）；WAFv2 填 ARN，不是 ID。
  # The web ACL the Free plan requires (cloudfront_free_plan.tf); WAFv2 takes the ARN, not the ID.
  web_acl_id = aws_wafv2_web_acl.releases.arn

  origin {
    domain_name              = aws_s3_bucket.releases.bucket_regional_domain_name
    origin_id                = local.releases_origin_id
    origin_access_control_id = aws_cloudfront_origin_access_control.releases.id
  }

  # 只下载：GET / HEAD，http 自动跳 https。
  # Downloads only: GET / HEAD, with http redirected to https.
  default_cache_behavior {
    target_origin_id       = local.releases_origin_id
    viewer_protocol_policy = "redirect-to-https"
    allowed_methods        = ["GET", "HEAD"]
    cached_methods         = ["GET", "HEAD"]
    cache_policy_id        = data.aws_cloudfront_cache_policy.caching_optimized.id
  }

  restrictions {
    geo_restriction {
      restriction_type = "none"
    }
  }

  # 先用 CloudFront 分配的 *.cloudfront.net 域名和它的证书；以后有自己的域名再换。
  # The assigned *.cloudfront.net domain and its certificate for now; switch when there is a custom domain.
  viewer_certificate {
    cloudfront_default_certificate = true
  }

  # 控制台「名称」一栏读的是 Name 标签；和 provider 的 default_tags 合并。
  # The console's Name column reads the Name tag; merged with the provider's default_tags.
  tags = {
    Name = "steal-app-releases"
  }
}

# MARK: - Bucket policy

# 只有这个 distribution 能读，而且只能读 app-releases/ 下的 .apk。这不算公开访问，Block Public Access 照开。
# 没给 ListBucket：不存在的 APK 返回 403 而不是 404，外人也就没法试出有哪些文件。
# Only this distribution may read, and only the .apk files under app-releases/. This is not public access, so Block
# Public Access stays on. No ListBucket: a missing APK returns 403 rather than 404, so nobody can probe which files exist.
data "aws_iam_policy_document" "releases_bucket" {
  statement {
    sid       = "CloudFrontReadsApks"
    actions   = ["s3:GetObject"]
    resources = ["${aws_s3_bucket.releases.arn}/${local.releases_prefix}*.apk"]

    principals {
      type        = "Service"
      identifiers = ["cloudfront.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "AWS:SourceArn"
      values   = [aws_cloudfront_distribution.releases.arn]
    }
  }
}

resource "aws_s3_bucket_policy" "releases" {
  bucket = aws_s3_bucket.releases.id
  policy = data.aws_iam_policy_document.releases_bucket.json

  # 先开好 Block Public Access 再挂策略，两个请求不会撞在一起。
  # Attach the policy after Block Public Access is in place so the two requests do not collide.
  depends_on = [aws_s3_bucket_public_access_block.releases]
}
