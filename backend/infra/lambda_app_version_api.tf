# app version 的 api Lambda（GET /v1/app/version）：原样返回发版 bucket 里的 app-releases/latest.json，
# 是 App 检查更新在 GitHub 失败时的兜底。只有两个文件、只用标准库与运行时自带的 boto3，不用打包脚本。
# The app version api Lambda (GET /v1/app/version): returns app-releases/latest.json from the release bucket as is,
# the fallback for the app's update check when GitHub fails. Two files, standard library plus the runtime's own boto3,
# so no build script is needed.

locals {
  app_version_api_function   = "steal-app-version-api"
  app_version_api_source_dir = "${local.backend_root}/functions/app_version_api"
  app_version_route_key      = "GET /v1/app/version"
}

data "archive_file" "app_version_api" {
  type        = "zip"
  output_path = "${local.backend_root}/build/app_version_api.zip"

  # 固定文件权限，两台开发机打出来的 zip 一样（同 lambda_sale_events_refresh.tf）。
  # Fixed file mode so both dev machines produce the same zip (as in lambda_sale_events_refresh.tf).
  output_file_mode = "0644"

  source {
    content  = file("${local.app_version_api_source_dir}/version_handler.py")
    filename = "version_handler.py"
  }

  source {
    content  = file("${local.app_version_api_source_dir}/version_core.py")
    filename = "version_core.py"
  }
}

resource "aws_cloudwatch_log_group" "app_version_api" {
  name              = "/aws/lambda/${local.app_version_api_function}"
  retention_in_days = 30
}

resource "aws_lambda_function" "app_version_api" {
  function_name    = local.app_version_api_function
  description      = "Serves GET /v1/app/version from app-releases/latest.json in S3."
  role             = aws_iam_role.app_version_api.arn
  runtime          = "python3.12"
  architectures    = ["arm64"]
  handler          = "version_handler.handler"
  filename         = data.archive_file.app_version_api.output_path
  source_code_hash = data.archive_file.app_version_api.output_base64sha256
  memory_size      = 128
  timeout          = 10

  environment {
    variables = {
      RELEASES_BUCKET_NAME = aws_s3_bucket.releases.bucket
    }
  }

  logging_config {
    log_format = "Text"
    log_group  = aws_cloudwatch_log_group.app_version_api.name
  }
}

# MARK: - IAM

resource "aws_iam_role" "app_version_api" {
  name               = "${local.app_version_api_function}-role"
  assume_role_policy = data.aws_iam_policy_document.lambda_assume.json
}

# 只读 latest.json、写自己的日志。
# Reads latest.json only and writes its own logs.
data "aws_iam_policy_document" "app_version_api" {
  # 还没发版时要 404：S3 只有在调用者能 ListBucket 时才对不存在的对象报 NoSuchKey（否则 AccessDenied → 503）。
  # 不加 s3:prefix 条件：GetObject 请求里没有 s3:prefix，带条件的 ListBucket 在这里不生效（同 sale-events 的两个角色）。
  # "No release yet" must be a 404: S3 reports NoSuchKey for a missing object only when the caller may ListBucket
  # (AccessDenied otherwise, which becomes a 503). No s3:prefix condition: a GetObject request carries no s3:prefix, so a
  # conditioned ListBucket would not count here (as in both sale-events roles).
  statement {
    sid       = "ListBucket"
    actions   = ["s3:ListBucket"]
    resources = [aws_s3_bucket.releases.arn]
  }

  statement {
    sid       = "ReadLatestJson"
    actions   = ["s3:GetObject"]
    resources = ["${aws_s3_bucket.releases.arn}/${local.releases_prefix}latest.json"]
  }

  statement {
    sid       = "WriteLogs"
    actions   = ["logs:CreateLogStream", "logs:PutLogEvents"]
    resources = ["${aws_cloudwatch_log_group.app_version_api.arn}:*"]
  }
}

resource "aws_iam_role_policy" "app_version_api" {
  name   = "app-version-read-access"
  role   = aws_iam_role.app_version_api.id
  policy = data.aws_iam_policy_document.app_version_api.json
}

# MARK: - API Gateway (the HTTP API and stage are in apigateway.tf)

resource "aws_apigatewayv2_integration" "app_version_api" {
  api_id                 = aws_apigatewayv2_api.public.id
  integration_type       = "AWS_PROXY"
  integration_uri        = aws_lambda_function.app_version_api.invoke_arn
  payload_format_version = "2.0"
}

resource "aws_apigatewayv2_route" "app_version" {
  api_id    = aws_apigatewayv2_api.public.id
  route_key = local.app_version_route_key
  target    = "integrations/${aws_apigatewayv2_integration.app_version_api.id}"
}

# 只允许从这条路由调用（stage / 方法 / 路径）。
# Invocable only through this route (stage / method / path).
resource "aws_lambda_permission" "app_version_api" {
  statement_id  = "AllowHttpApiInvoke"
  action        = "lambda:InvokeFunction"
  function_name = aws_lambda_function.app_version_api.function_name
  principal     = "apigateway.amazonaws.com"
  source_arn    = "${aws_apigatewayv2_api.public.execution_arn}/*/GET/v1/app/version"
}
