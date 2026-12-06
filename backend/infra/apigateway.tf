# 所有公开接口共用一个 HTTP API 和 $default stage；每个接口的集成、路由、调用权限写在它自己的 lambda_*.tf。
# Every public endpoint shares one HTTP API and its $default stage; each endpoint's integration, route and invoke
# permission live in its own lambda_*.tf.

resource "aws_apigatewayv2_api" "public" {
  name          = "steal-public-api"
  protocol_type = "HTTP"
  description   = "steaL public data API (GET /v1/sale-events, GET /v1/app/version)."
}

# $default stage 自动部署；限流是整个 stage 的上限，超出返回 429。
# The $default stage deploys automatically; throttling caps the whole stage and returns 429 beyond it.
resource "aws_apigatewayv2_stage" "default" {
  api_id      = aws_apigatewayv2_api.public.id
  name        = "$default"
  auto_deploy = true

  default_route_settings {
    throttling_rate_limit  = 10
    throttling_burst_limit = 20
  }
}
