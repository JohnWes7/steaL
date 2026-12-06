# 多个文件共用的 locals；只有一个文件用的写在那个文件顶部。
# Locals shared by several files; one used by a single file sits at the top of that file.

locals {
  # 相对路径：它会经 Lambda 的 filename 进 state，写绝对路径的话 Mac 和 Windows 每次 plan 都有差异。
  # Relative path: it reaches the state through the Lambda's filename, so an absolute path would differ between
  # the Mac and Windows on every plan.
  backend_root = "${path.module}/.."
}
