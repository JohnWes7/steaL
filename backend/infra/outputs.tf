output "refresh_function_name" {
  description = "手动调用：aws lambda invoke --function-name <它> --payload '{\"store\":\"steam\"}' ... / Manual invocation target."
  value       = aws_lambda_function.refresh.function_name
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
