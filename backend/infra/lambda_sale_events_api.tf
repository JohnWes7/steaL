# sale-events 的 api Lambda（GET /v1/sale-events）：读 S3 里各商店的文件，合并后返回。只有两个文件、只用标准库与运行时自带的 boto3，不用打包脚本。
# The sale-events api Lambda (GET /v1/sale-events): reads each store's file from S3 and returns them merged. Two files, standard library plus the
# runtime's own boto3, so no build script is needed.

locals {
  sale_events_api_function   = "steal-sale-events-api"
  sale_events_api_source_dir = "${local.backend_root}/functions/sale_events_api"
}

data "archive_file" "sale_events_api" {
  type        = "zip"
  output_path = "${local.backend_root}/build/api.zip"

  # 固定文件权限，两台开发机打出来的 zip 一样（同 lambda_sale_events_refresh.tf）。
  # Fixed file mode so both dev machines produce the same zip (as in lambda_sale_events_refresh.tf).
  output_file_mode = "0644"

  source {
    content  = file("${local.sale_events_api_source_dir}/api_handler.py")
    filename = "api_handler.py"
  }

  source {
    content  = file("${local.sale_events_api_source_dir}/api_core.py")
    filename = "api_core.py"
  }
}

resource "aws_cloudwatch_log_group" "sale_events_api" {
  name              = "/aws/lambda/${local.sale_events_api_function}"
  retention_in_days = 30
}

resource "aws_lambda_function" "sale_events_api" {
  function_name    = local.sale_events_api_function
  description      = "Serves GET /v1/sale-events from the store files in S3."
  role             = aws_iam_role.sale_events_api.arn
  runtime          = "python3.12"
  architectures    = ["arm64"]
  handler          = "api_handler.handler"
  filename         = data.archive_file.sale_events_api.output_path
  source_code_hash = data.archive_file.sale_events_api.output_base64sha256
  memory_size      = 128
  timeout          = 10

  environment {
    variables = {
      BUCKET_NAME = aws_s3_bucket.sale_events.bucket
    }
  }

  logging_config {
    log_format = "Text"
    log_group  = aws_cloudwatch_log_group.sale_events_api.name
  }
}

# MARK: - IAM

resource "aws_iam_role" "sale_events_api" {
  name               = "${local.sale_events_api_function}-role"
  assume_role_policy = data.aws_iam_policy_document.lambda_assume.json
}

# 只读：列出与读取 sale-events/ 下的对象、写自己的日志。
# Read only: list and read objects under sale-events/ and write its own logs.
data "aws_iam_policy_document" "sale_events_api" {
  statement {
    sid       = "ListBucket"
    actions   = ["s3:ListBucket"]
    resources = [aws_s3_bucket.sale_events.arn]
  }

  statement {
    sid       = "ReadData"
    actions   = ["s3:GetObject"]
    resources = ["${aws_s3_bucket.sale_events.arn}/${local.sale_events_prefix}*"]
  }

  statement {
    sid       = "WriteLogs"
    actions   = ["logs:CreateLogStream", "logs:PutLogEvents"]
    resources = ["${aws_cloudwatch_log_group.sale_events_api.arn}:*"]
  }
}

resource "aws_iam_role_policy" "sale_events_api" {
  name   = "api-read-access"
  role   = aws_iam_role.sale_events_api.id
  policy = data.aws_iam_policy_document.sale_events_api.json
}

# MARK: - API Gateway (the HTTP API and stage are in apigateway.tf)

resource "aws_apigatewayv2_integration" "sale_events_api" {
  api_id                 = aws_apigatewayv2_api.public.id
  integration_type       = "AWS_PROXY"
  integration_uri        = aws_lambda_function.sale_events_api.invoke_arn
  payload_format_version = "2.0"
}

resource "aws_apigatewayv2_route" "sale_events" {
  api_id    = aws_apigatewayv2_api.public.id
  route_key = "GET /v1/sale-events"
  target    = "integrations/${aws_apigatewayv2_integration.sale_events_api.id}"
}

resource "aws_lambda_permission" "sale_events_api" {
  statement_id  = "AllowHttpApiInvoke"
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.sale_events_api.function_name
  principal     = "apigateway.amazonaws.com"
  source_arn    = "${aws_apigatewayv2_api.public.execution_arn}/*/*"
}
