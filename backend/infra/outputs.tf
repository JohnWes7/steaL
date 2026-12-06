output "app_download_base_url" {
  description = "国内下载 APK 的地址前缀，后面接 steaL-x.y.z.apk（发版 workflow 的仓库变量 APP_DOWNLOAD_BASE_URL）/ APK download URL prefix for mainland China, followed by steaL-x.y.z.apk (the release workflow's APP_DOWNLOAD_BASE_URL repository variable)."
  value       = "https://${aws_cloudfront_distribution.releases.domain_name}/${local.releases_prefix}"
}

output "app_version_url" {
  description = "App 版本接口地址 / App version endpoint URL."
  value       = "${aws_apigatewayv2_stage.default.invoke_url}v1/app/version"
}

output "refresh_function_name" {
  description = "手动调用：aws lambda invoke --function-name <它> --payload '{\"store\":\"steam\"}' ... / Manual invocation target."
  value       = aws_lambda_function.refresh.function_name
}

output "release_role_arn" {
  description = "发版 workflow 用 OIDC 扮演的角色（仓库变量 AWS_RELEASE_ROLE_ARN）/ Role the release workflow assumes through OIDC (the AWS_RELEASE_ROLE_ARN repository variable)."
  value       = aws_iam_role.release_publisher.arn
}

output "releases_bucket_name" {
  description = "发版 bucket / Release bucket."
  value       = aws_s3_bucket.releases.bucket
}

output "sale_events_api_function_name" {
  description = "sale-events api Lambda 的名字 / The sale-events api Lambda's name."
  value       = aws_lambda_function.sale_events_api.function_name
}

output "sale_events_bucket_name" {
  description = "活动数据 bucket / Event data bucket."
  value       = aws_s3_bucket.sale_events.bucket
}

output "sale_events_url" {
  description = "活动接口地址 / Sale events endpoint URL."
  value       = "${aws_apigatewayv2_stage.default.invoke_url}v1/sale-events"
}
