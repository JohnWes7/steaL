# 2026-12-06 整理 infra 时改的资源名：只改 state 里的地址，AWS 上的资源不动（plan 显示 "has moved"）。
# state 只有一份（S3，两台机器共用），apply 过一次就可以删掉这个文件。
# Resource names changed when infra was tidied on 2026-12-06: only the state addresses change and nothing in AWS is
# touched (plan shows "has moved"). There is one state (in S3, shared by both machines), so delete this file after
# one apply.

# MARK: - 活动数据 bucket / Event data bucket

moved {
  from = aws_s3_bucket.data
  to   = aws_s3_bucket.sale_events
}

moved {
  from = aws_s3_bucket_public_access_block.data
  to   = aws_s3_bucket_public_access_block.sale_events
}

moved {
  from = aws_s3_bucket_ownership_controls.data
  to   = aws_s3_bucket_ownership_controls.sale_events
}

moved {
  from = aws_s3_bucket_server_side_encryption_configuration.data
  to   = aws_s3_bucket_server_side_encryption_configuration.sale_events
}

moved {
  from = aws_s3_bucket_versioning.data
  to   = aws_s3_bucket_versioning.sale_events
}

moved {
  from = aws_s3_bucket_lifecycle_configuration.data
  to   = aws_s3_bucket_lifecycle_configuration.sale_events
}

# MARK: - sale-events api Lambda

moved {
  from = aws_cloudwatch_log_group.api
  to   = aws_cloudwatch_log_group.sale_events_api
}

moved {
  from = aws_lambda_function.api
  to   = aws_lambda_function.sale_events_api
}

moved {
  from = aws_iam_role.api
  to   = aws_iam_role.sale_events_api
}

moved {
  from = aws_iam_role_policy.api
  to   = aws_iam_role_policy.sale_events_api
}

moved {
  from = aws_apigatewayv2_integration.api
  to   = aws_apigatewayv2_integration.sale_events_api
}

moved {
  from = aws_lambda_permission.api_gateway
  to   = aws_lambda_permission.sale_events_api
}
