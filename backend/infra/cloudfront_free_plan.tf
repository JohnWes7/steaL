# CloudFront 包月 Free 套餐：$0/月，含 100 GB 流量 + 100 万次请求，超出只会变慢、不会收费。
# 套餐要求正好挂一个 distribution 和一个 WAF web ACL，所以自己建一个只放一条限速规则的 web ACL；
# 套餐外单独的 web ACL 每月至少 $5，套餐内不另收费。
# The CloudFront flat-rate Free plan: $0 a month with 100 GB of transfer and 1 million requests; going over only slows
# things down and is never billed. The plan requires exactly one distribution and one WAF web ACL, so we create a web
# ACL with a single rate rule; a web ACL outside the plan costs at least $5 a month, inside it nothing extra.
#
# 订阅期间不能拿掉 / 换 web ACL，也不能删 distribution。删掉这个订阅资源就是退订（Free 立即生效），之后才能改。
# 订阅不成功（比如账号不符合条件）就删掉这整个文件和 distribution 的 web_acl_id，distribution 退回按量付费。
# While subscribed, the web ACL cannot be removed or replaced and the distribution cannot be deleted. Destroying the
# subscription resource cancels it (immediately for Free), after which they can change. If subscribing fails (for
# example the account is not eligible), delete this whole file and the distribution's web_acl_id, and the distribution
# falls back to pay-as-you-go.

# CLOUDFRONT 范围的 web ACL 只能建在 us-east-1；provider 6.x 的资源级 region 参数直接指定，不用另配 provider。
# A CLOUDFRONT-scoped web ACL lives only in us-east-1; provider 6.x's per-resource region argument sets it, so no
# extra provider configuration is needed.
resource "aws_wafv2_web_acl" "releases" {
  name        = "steal-app-releases"
  description = "Free plan web ACL for the steaL APK downloads."
  scope       = "CLOUDFRONT"
  region      = "us-east-1"

  default_action {
    allow {}
  }

  # 同一个 IP 5 分钟内超过 100 次就拦一阵：正常用户一次只下一个包，挡的是有人反复刷流量把套餐额度用完、拖慢别人。
  # An IP making more than 100 requests in 5 minutes is blocked for a while: a real user downloads one package, so this
  # only stops someone hammering the mirror until the plan's allowance runs out and slows everyone else down.
  rule {
    name     = "rate-limit-per-ip"
    priority = 0

    action {
      block {}
    }

    statement {
      rate_based_statement {
        limit                 = 100
        evaluation_window_sec = 300
        aggregate_key_type    = "IP"
      }
    }

    visibility_config {
      cloudwatch_metrics_enabled = true
      metric_name                = "steal-app-releases-rate-limit"
      sampled_requests_enabled   = true
    }
  }

  visibility_config {
    cloudwatch_metrics_enabled = true
    metric_name                = "steal-app-releases"
    sampled_requests_enabled   = true
  }
}

resource "aws_pricingplanmanager_subscription" "releases" {
  plan_family = "CloudFront"
  plan_tier   = "FREE"

  resource_arns = [
    aws_cloudfront_distribution.releases.arn,
    aws_wafv2_web_acl.releases.arn,
  ]
}
