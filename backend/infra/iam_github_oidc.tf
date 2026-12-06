# GitHub OIDC：发版 workflow（.github/workflows/release.yml）用 GitHub 签发的短期令牌换这个角色的临时凭证，
# 往发版 bucket 上传 APK 和 latest.json（s3_app_releases.tf）；GitHub 里不存长期 access key。
# GitHub OIDC: the release workflow (.github/workflows/release.yml) trades a short-lived GitHub-issued token for this
# role's temporary credentials and uploads the APKs and latest.json to the release bucket (s3_app_releases.tf); no
# long-lived access key is stored in GitHub.

locals {
  github_oidc_host = "token.actions.githubusercontent.com"

  # 本仓库用不可变的 sub（2026-07-15 之后建的仓库默认如此）：owner 和仓库名后面带数字 ID，改名或删了重建同名仓库
  # 都对不上。用 `gh api repos/JohnWes7/steaL/actions/oidc/customization/sub` 查（use_immutable_subject: true）。
  # This repository uses the immutable sub (the default for repositories created after 2026-07-15): the owner and
  # repository names carry numeric IDs, so a rename or a recreated repository with the same name never matches.
  # Check with `gh api repos/JohnWes7/steaL/actions/oidc/customization/sub` (use_immutable_subject: true).
  github_repo_subject = "repo:JohnWes7@71420889/steaL@1417154794"
}

# 一个账号对同一个 URL 只能有一个 provider。thumbprint_list 不写：AWS 对 GitHub 用自己信任的根证书验证。
# An account may hold only one provider per URL. No thumbprint_list: AWS verifies GitHub against its own trusted roots.
resource "aws_iam_openid_connect_provider" "github" {
  url            = "https://${local.github_oidc_host}"
  client_id_list = ["sts.amazonaws.com"]
}

# 只有本仓库推 v* tag 触发的 workflow 能扮演（release.yml 没用 environment，所以 sub 是 ref 的格式）。
# 测试 tag（v0.1.1-test）也匹配，由 workflow 自己决定只传它自己的 APK。
# Only workflows triggered by a v* tag push in this repository may assume it (release.yml uses no environment, so the
# sub has the ref form). Test tags (v0.1.1-test) match too; the workflow itself uploads only their own APK.
data "aws_iam_policy_document" "release_publisher_assume" {
  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]

    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }

    condition {
      test     = "StringEquals"
      variable = "${local.github_oidc_host}:aud"
      values   = ["sts.amazonaws.com"]
    }

    condition {
      test     = "StringLike"
      variable = "${local.github_oidc_host}:sub"
      values   = ["${local.github_repo_subject}:ref:refs/tags/v*"]
    }
  }
}

resource "aws_iam_role" "release_publisher" {
  name               = "steal-release-publisher"
  description        = "Assumed by the steaL release workflow (v* tags) to upload APKs and latest.json."
  assume_role_policy = data.aws_iam_policy_document.release_publisher_assume.json
}

# 只能往 app-releases/ 下写，不能读、不能删、不能列。
# APK 超过 8 MB 时 aws s3 cp 会分段上传：开始、传段、完成都算 PutObject；失败时它会取消分段上传，要另给
# AbortMultipartUpload，不然残段留在 bucket 里。
# Write-only under app-releases/: no reading, deleting or listing.
# aws s3 cp uploads an APK over 8 MB in parts: starting, uploading parts and completing all count as PutObject; on
# failure it aborts the upload, which needs AbortMultipartUpload, or the leftover parts stay in the bucket.
data "aws_iam_policy_document" "release_publisher" {
  statement {
    sid       = "UploadReleases"
    actions   = ["s3:PutObject", "s3:AbortMultipartUpload"]
    resources = ["${aws_s3_bucket.releases.arn}/${local.releases_prefix}*"]
  }
}

resource "aws_iam_role_policy" "release_publisher" {
  name   = "upload-app-releases"
  role   = aws_iam_role.release_publisher.id
  policy = data.aws_iam_policy_document.release_publisher.json
}
