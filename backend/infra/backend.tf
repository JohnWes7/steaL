# state 放 S3（bucket 见 s3_terraform_state.tf），Mac 和 Windows 共用；里面有 DeepSeek key 明文，所以加密。
# use_lockfile 在 S3 里放一个 .tflock 锁文件，两台机器不会同时 apply。
# backend 块不能用变量，bucket 名和 profile 只能写死。
# State lives in S3 (bucket in s3_terraform_state.tf), shared by the Mac and Windows; it holds the DeepSeek key in
# plain text, hence encryption. use_lockfile keeps a .tflock file in S3 so two machines never apply at once.
# Backend blocks cannot use variables, so the bucket name and profile are written out.

terraform {
  backend "s3" {
    bucket       = "steal-tfstate-337173663683"
    key          = "backend/terraform.tfstate"
    region       = "ap-east-1"
    profile      = "steal"
    encrypt      = true
    use_lockfile = true
  }
}
