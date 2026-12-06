# 多个文件共用的 data source；只有一个文件用的写在那个文件里，跟引用它的资源放一起。
# Data sources shared by several files; one used by a single file stays there, next to what references it.

# 账号 ID：bucket 名（全球唯一）和 Scheduler 的信任条件都用它。
# The account ID: used by bucket names (globally unique) and by the Scheduler's trust condition.
data "aws_caller_identity" "current" {}

# 所有 Lambda 角色共用的信任策略：只有 Lambda 服务能扮演。
# The trust policy every Lambda role shares: only the Lambda service may assume it.
data "aws_iam_policy_document" "lambda_assume" {
  statement {
    actions = ["sts:AssumeRole"]

    principals {
      type        = "Service"
      identifiers = ["lambda.amazonaws.com"]
    }
  }
}
