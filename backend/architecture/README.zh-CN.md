# steaL 后端：架构

[English](README.md)

本文说明 [architecture.png](architecture.png) 这张后端架构图（可编辑的源文件：[architecture.drawio](architecture.drawio)）。
下文的圆圈编号 ① 到 ⑫ 对应图里带编号的箭头。

![后端架构](architecture.png)

> **现状。** 图上画的是目标架构。促销活动日历（①、④–⑦）和 GitHub Release 发版 workflow（⑨、⑩）已上线；
> App 版本接口和 APK 国内镜像（②、⑧、⑪、⑫）部署了一部分：`steal-app-version-api` Lambda、发版 bucket、CloudFront（含 WAF 和
> Free 套餐）、GitHub OIDC 角色已经建好，发版 workflow 的上传还在做。已部署了什么以 [`../README.md`](../README.md) 为准。

## 1. 总览

AWS 上的东西都在香港（`ap-east-1`），离中国大陆近，全部由 [`../infra/`](../infra/) 的 Terraform 管理。
App 还直接调用几个第三方接口（ITAD、Steam、iOS 的 Firebase），它们不属于这个后端，图里没画；
只画了检查更新用的 GitHub 接口。

| 在哪 | 服务 | 作用 |
|---|---|---|
| AWS | API Gateway（HTTP API） | 对外的只读接口，整个 stage 限流每秒 10 次（突发 20） |
| AWS | Lambda `steal-sale-events-api` | `GET /v1/sale-events`：把各商店的文件合并成一份列表 |
| AWS | Lambda `steal-app-version-api` | `GET /v1/app/version`：返回 `latest.json`，检查更新的兜底 |
| AWS | Lambda `steal-sale-events-refresh` | 每次刷新一个商店：抓取、DeepSeek 抄日期、校验、保存 |
| AWS | EventBridge Scheduler | 每个商店一个每周的定时器 |
| AWS | S3 `steal-sale-events-<账号>` | `sale-events/{store}.json` 和校验不过的 AI 输出 |
| AWS | S3 `steal-app-releases-<账号>` | `latest.json` 和国内镜像的 APK |
| AWS | CloudFront + WAF | 从私有的发版 bucket 公开下载 APK，用包月 Free 套餐 |
| AWS | IAM | 每个 Lambda 一个角色、scheduler 的角色、GitHub OIDC 发版角色 |
| AWS | CloudWatch Logs | 各 Lambda 的日志，留 30 天 |
| AWS | S3 `steal-tfstate-<账号>` | Terraform state（加密、开版本控制） |
| GitHub | Actions `release.yml` | 推 `v*` tag 时：编译、签名、核对 APK，然后发布 |
| GitHub | Releases / REST API | 带 APK 的 Release 页；`releases/latest` 是检查更新的第一来源 |
| 第三方 | 商店页面、DeepSeek API | 促销日期的来源，和抄日期的模型 |

## 2. 读接口（① ②）

两个接口在同一个 HTTP API 后面，**每个接口一个 Lambda**：

- `steal-sale-events-api`（①）读全部 `sale-events/*.json`，去掉已结束的、按开始时间排序，返回时带
  `Cache-Control: public, max-age=3600`（数据每周才刷新）。
- `steal-app-version-api`（②）原样返回 `app-releases/latest.json`，带 `Cache-Control: public, max-age=300`，
  发版后在 App 里手动检查，最多 5 分钟就能看到新版本。还没发过正式版时没有 `latest.json`，返回 404。

每个接口一个 Lambda：每个函数只做一件事，各自的角色只能读自己的数据（AWS 建议用单一用途的函数，
而不是一个函数接很多路由）。两个 Lambda 都只用标准库和运行时自带的 boto3；核心逻辑与云无关，
只有很薄的 `*_handler.py` 入口知道 AWS。

错误是 RFC 9457 `application/problem+json`（读不到存储 503、数据损坏 500）。网关自己还会返回：
超过限流 429、Lambda 并发打满 503，客户端对这两种都稍后重试。

## 3. 检查更新与下载 APK（② ③ ⑧）

Android App 每次冷启动检查一次更新，设置页也能手动检查：

1. 先问 GitHub REST API 的 `releases/latest`（③，5 秒超时），它只返回正式版。
2. GitHub 失败或 404 时才问 `GET /v1/app/version`（②）。这在中国大陆很重要：GitHub 经常很慢或打不开。
3. 两边的回答里都有下载链接，App 交给浏览器打开，下载直接走 CloudFront（⑧）：**下载不经过 API Gateway 和 Lambda。**

`latest.json` 有四个必填的字符串字段，和 App 的 DTO 一致；以后只能加字段，不能删或改名（老版本 App 一直在请求）：

```json
{
  "versionName": "1.0.0",
  "notes": "### Added\n\n- …\n\n### 新增\n\n- …",
  "downloadUrl": "https://<distribution>.cloudfront.net/app-releases/steaL-1.0.0.apk",
  "releaseUrl": "https://github.com/JohnWes7/steaL/releases/tag/v1.0.0"
}
```

发版 bucket 里的文件：

| Key | 什么时候写 | 给谁用 |
|---|---|---|
| `app-releases/steaL-x.y.z.apk` | 每个版本写一次，不覆盖 | `latest.json` 的 `downloadUrl`，以及那个版本 Release 页上的「国内下载」链接 |
| `app-releases/steaL-latest.apk` | 每次正式版覆盖 | 只给 README 的下载链接用，链接永远不用改 |
| `app-releases/latest.json` | 每次正式版覆盖 | 只有 `steal-app-version-api` 读（不公开） |

更新弹窗故意链接**带版本号**的文件：固定名字的文件可能被 CDN 缓存成旧的，弹窗说 1.2.0、下到的却是 1.1.0，
下次启动又弹，循环。README 下到旧的 `steaL-latest.apk` 没关系，装上后 App 会自动检查更新。

CloudFront 通过 Origin Access Control 读私有 bucket，只能读 `*.apk`；bucket 一直开着 Block Public Access。
distribution 用 CloudFront 的包月 **Free** 套餐：每月 100 GB、100 万次请求，超出也不收费（只可能变慢）；
挂在上面的 WAF web ACL 包含在套餐里。

## 4. 促销活动刷新（④–⑦）

④ 每个商店有一个每周的 EventBridge Scheduler 定时器，用 `{"store": "..."}` 调 refresh Lambda。
⑤ Lambda 抓这个商店的官方来源（Steamworks 活动页、Epic 开发者论坛的季度指南、itch.io 博客 RSS；GOG 由 agent 自己搜索、打开网页）。
⑥ DeepSeek 只抄名字和日期，时区、id、校验都由代码做。
⑦ 校验通过就整份替换这个商店的文件（GOG 按条 upsert）；不通过就存进 `sale-events/rejected/`，旧数据保留。
失败不自动重试，下一次定时会再跑。各来源的细节见 [`../README.md`](../README.md)。

## 5. 发版流水线（⑨–⑫）

⑨ 推 `v*` tag 会启动 [`.github/workflows/release.yml`](../../.github/workflows/release.yml)：检查 tag 格式，
截出 `CHANGELOG.md` 里这个版本的那一段，编译 release APK；签名证书或 `versionName` 不对就失败。然后按这个顺序：

1. ⑪ 用 GitHub 的 OIDC token 换发版角色的临时凭证。GitHub 里不存长期的 AWS key。
2. ⑫ 上传 `steaL-x.y.z.apk`；正式版还覆盖 `steaL-latest.apk`。
3. ⑩ 发布 GitHub Release：APK、CHANGELOG 那一段、这个版本的国内下载链接和 APK 的 SHA-256。
4. ⑫ 正式版**最后**写 `latest.json`，所以它永远不会指向还不存在的文件或页面。

带 `-` 的 tag（如 `v0.1.1-test`）是 pre-release：只上传自己的 APK，不碰 `steaL-latest.apk` 和 `latest.json`，
可以把整条链路测一遍，又不会给任何人弹更新。

## 6. 安全

- **所有 bucket 都是私有的**，开着 Block Public Access 和 SSE-S3 加密。公开读取只走 CloudFront，而且只有 `*.apk`。
- **每件事一个 IAM 角色**，只给需要的最小权限：

  | 角色 | 能做什么 |
  |---|---|
  | `steal-sale-events-api` | 列出、读取 `sale-events/` |
  | `steal-app-version-api` | 读 `app-releases/latest.json` |
  | `steal-sale-events-refresh` | 读写 `sale-events/` |
  | Scheduler | 只能调 refresh Lambda |
  | GitHub 发版角色 | 只能对 `app-releases/*` 做 `PutObject`；通过 GitHub OIDC 只信任本仓库的 `v*` tag |

- **密钥。** DeepSeek key 是 refresh Lambda 的环境变量（静态加密），由不提交的 `terraform.tfvars` 传给 Terraform。
  Terraform state 里有它，所以 state bucket 加密、开版本控制、私有。签名 keystore 只在 GitHub Actions 的 Secrets 里；
  workflow 发布前核对证书的 SHA-256。
- **防滥用。** API Gateway 限流限制请求速率；CloudFront 包月套餐加 WAF，让刷下载的费用封顶在 $0。

## 7. 成本

预计每月账单为零：这个流量下 Lambda、API Gateway、S3、Scheduler 都在免费额度内，CloudFront 用包月 Free 套餐。
会变动的成本只有刷新时调用的 DeepSeek（预付费）。账号有每月 $1 的 AWS Budget 提醒。
如果以后用不了包月套餐，distribution 可以退回 CloudFront 按量付费（每月 1 TB 免费），下载地址都不用改；
但那时要删掉 WAF web ACL，因为套餐外它每月至少 $5。

## 8. 关键设计决定

| 决定 | 理由 |
|---|---|
| AWS 香港 | 离中国大陆最近、又不需要 ICP 备案的区域 |
| 每个接口一个 Lambda | 单一职责、最小权限的角色、互不影响地部署 |
| S3 里放 JSON 文件，不用数据库 | 每个文件只有一个写入者、整份替换、版本控制可回滚；读取便宜 |
| 核心逻辑与云无关，AWS 入口很薄 | 业务逻辑能在本地跑；换云只换 handler 和 Terraform |
| GitHub 优先，自建后端兜底 | GitHub 不需要自己的基础设施；后端覆盖 GitHub 打不开的网络 |
| 更新用带版本号的 APK 名字 | 避免 CDN 缓存旧文件导致无限弹更新 |
| `latest.json` 最后写 | 它永远不会指向还没上传的 APK 或还没建好的 Release 页 |
| GitHub OIDC，不用 access key | 没有能泄露的长期凭证；角色只信任本仓库的 tag |
| CloudFront 包月 Free 套餐 | 就算下载被刷，费用也不会涨 |

## 9. 维护这张图

- `architecture.drawio` 是唯一的源文件，只改它，不要改 PNG。中英两份 README 用同一张图，图里的文字只用英文。
- 用 [draw.io 桌面版](https://github.com/jgraph/drawio-desktop)、[app.diagrams.net](https://app.diagrams.net)
  或 VS Code 的「Draw.io Integration」扩展打开。图标来自 draw.io 的 AWS 4 图标库。
- 改完在 `backend/architecture/` 里导出新的 `architecture.png`：

  ```sh
  draw.io --export --format png --scale 1 --border 10 --output architecture.png architecture.drawio
  ```

  Windows 上按用户安装时，可执行文件是 `%LOCALAPPDATA%\Programs\draw.io\draw.io.exe`。
- 图里图例的编号流程要和本文（两种语言）保持一致。
