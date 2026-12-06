# backend

steaL 的自建后端，管两件事：

- **促销活动日历**：定期抓各商店官方公布的全站促销日期，用 DeepSeek 抄出日期，校验后存成 JSON，
  由只读接口 `GET /v1/sale-events` 合并返回。
- **Android 检查更新的兜底和 APK 国内镜像**：发版 workflow 把 APK 和 `latest.json` 传到 S3，
  `GET /v1/app/version` 原样返回 `latest.json`，APK 经 CloudFront 下载（见「发版」）。

已部署到 AWS 香港（见「部署」），两个接口本地也能完整跑一遍；业务代码不依赖任何云 SDK，AWS 专用的只有四个薄文件（见「目录」）。

架构图（服务、编号流程、安全、成本、设计决定）见 [`architecture/`](architecture/README.zh-CN.md)。

调用方：

- `GET /v1/sale-events`：iOS 的 `SaleEventsAPI`（Sales tab，`iosApp/steaL/Services/SaleEventsAPI.swift`）；Android 的 Sales 页用 shared 模块的 `SaleEventsApi`（`shared/src/commonMain/kotlin/io/github/johnwes7/steal/shared/services/SaleEventsApi.kt`）。
- `GET /v1/app/version`：只有 Android，shared 模块的 `AppUpdateApi`（`shared/src/commonMain/kotlin/io/github/johnwes7/steal/shared/services/AppUpdateApi.kt`）先问 GitHub 的 `releases/latest`，失败或 404 才调它。
- Android 的后端地址在 `androidApp` 的 `config/Config.kt`。

## 运行

需要 [uv](https://docs.astral.sh/uv/) 和 Python 3.12。命令都在 `backend/` 里执行。

```sh
cp .env.example .env                                   # 填 DEEPSEEK_API_KEY
uv run python scripts/refresh_local.py --text-only     # 只看预处理后的正文，不调 AI
uv run python scripts/refresh_local.py                 # 刷新全部商店，写进 .data/sale-events/
uv run python scripts/refresh_local.py --store epic    # 只刷新一个商店（steam / epic / itchio / gog）
uv run python scripts/serve_local.py                   # http://127.0.0.1:8000/v1/sale-events 和 /v1/app/version
uv run pytest                                          # 测试不联网、不调 AI、不碰真 AWS（S3 用 moto 模拟）
uv run python scripts/build_refresh_lambda.py          # 打包 refresh Lambda（Linux arm64）到 build/refresh/
```

`refresh_local.py` 还有 `--out <目录>`（默认 `.data/`）和 `--verbose`；`serve_local.py` 有 `--data` / `--host` / `--port`。
本地的 `/v1/app/version` 读 `.data/app-releases/latest.json`（线上由发版 workflow 写，本地要自己放一份，格式见下面「接口」）；没有这个文件时返回 404，同线上还没发过正式版。
`.env` 里还可以填 `DEEPSEEK_MODEL` / `DEEPSEEK_BASE_URL`，默认值在 `extraction.py`（`deepseek-flash`、`https://api.deepseek.com`）。
打包脚本平时不用手动跑：`terraform apply` 发现源码变了会自动调它。

## 目录

```
src/sale_events/        刷新逻辑（一个包）
  steam.py              Steam：抓页面、预处理、prompt、补时刻
  epic.py               Epic：找季度指南、预处理、prompt、补时刻
  itchio.py             itch.io：读官方博客 RSS、预处理、prompt、补时刻
  agent.py              通用的找活动 agent：自己搜索、打开网页、提交带引文的活动，代码逐条核对
  gog.py                GOG：只有一份 agent 配置
  extraction.py         通用的 DeepSeek 调用（prompt 和输出结构由商店模块传入）
  html_text.py          通用的 HTML 转纯文本（Epic、itch.io 共用）
  validation.py         校验规则
  storage.py            存储接口 + 本地文件实现
  refresh.py            每个商店一次刷新的编排
  runner.py             按商店名接好抓取 / AI / 存储，本地脚本与 Lambda 共用
  models.py / normalize.py   数据模型、时区换算与 id
functions/sale_events_api/api_core.py             读接口的核心逻辑（不是入口）：只用标准库，与云无关
functions/sale_events_api/api_handler.py          AWS 专用：Lambda 入口，从 S3 读文件交给 api_core.py
functions/app_version_api/version_core.py         版本接口的核心逻辑（不是入口）：原样返回 latest.json，只用标准库，与云无关
functions/app_version_api/version_handler.py      AWS 专用：Lambda 入口，从 S3 读 app-releases/latest.json 交给 version_core.py
functions/sale_events_refresh/refresh_handler.py  AWS 专用：Lambda 入口，每次刷新事件里的一个商店，没写成就抛错
functions/sale_events_refresh/s3_store.py         AWS 专用：EventStore 的 S3 实现
architecture/           架构图：architecture.drawio（源文件）、导出的 architecture.png、中英两份 README
infra/                  Terraform（AWS）：按「服务_用途.tf」分文件（s3_*、lambda_*、apigateway、scheduler_*），共用的在 main.tf / locals.tf
scripts/                本地入口与打包脚本（不打包上云）
tests/                  pytest；fixtures/ 是存下来的真实页面
```

## 一次刷新做什么

1. 抓页面 → 2. 预处理成纯文本 → 3. DeepSeek 抄出名字和日期 → 4. 代码补上时刻、换成 UTC、生成 id →
5. 校验 → 6. 整份替换这个商店的文件。

AI 只负责抄日期；时区、id、来源网址都由代码处理。任何一步校验不通过，这次结果整份作废，旧数据保留，
AI 的输出与错误清单存进 `sale-events/rejected/{store}-{时间}.json`（本地在 `.data/` 下，云上在 S3 bucket 里，留 90 天），方便排查。

Steam 和 Epic 是完整的日程表，一条都没有、或比上一份少一半以上，都算出错；itch.io 只在促销期间有公告，空列表是正常的。
GOG 走 agent，流程不同，见下面「GOG（agent）」。

## 数据来源

### Steam

固定抓 Steamworks 的 [Upcoming Steam Events](https://partner.steamgames.com/doc/marketing/upcoming_events)，
这是 Valve 写给开发者的完整日程，大约能看到半年后。开始和结束都是**太平洋时间上午 10 点**（各活动子页写明了）。

`kind` 按活动在页面上的哪一节分：`seasonalSale`（Seasonal Sales）、`themedFest`（Themed Sale Events）、`nextFest`（Next Fest）。

### Epic

Epic 员工每个季度会在开发者论坛发一篇「`YYYY Qn Promotional Guide`」，列出这个季度全部全站促销的日期，
一般提前 1 到 1.5 个月发，例如 [2026 Q4 Promotional Guide](https://forums.unrealengine.com/t/2026-q4-promotional-guide-egs-promotions/2746185)。

**帖子网址每季度都不一样，所以代码里不写死网址**，每次刷新都重新找（`epic.fetch_guides`）：

1. 请求论坛（Discourse）的搜索接口 `search.json?q="Promotional Guide" order:latest`；
2. 只留标题以 `YYYY Qn Promotional Guide` 开头的帖子，从标题读出年份和季度；
3. 按年份 + 季度排序，取最新两篇（当前季度 + 下一季度）；
4. 用帖子 id 请求 `/t/{id}.json` 拿正文，**只认 Epic 员工发的帖子**（论坛谁都能发帖，防假指南）；
5. 来源网址用这次拿到的 slug 和 id 拼成 `/t/{slug}/{id}`。

新一季的指南发出来后，下一次刷新会自动选中它，不用改代码。

时刻：指南只写日期，时刻按**太平洋时间早上 8 点**（美东 11 点）处理。这是推断的：
2025 年 Holiday Sale 指南写 12/11 – 1/8，Epic 日本官方新闻稿写日本时间 12/12 凌晨 1 点 – 1/9 凌晨 1 点，换算正好是两天的 8:00 PST。

Epic 的活动不分类，`kind` 都是 `sale`。

### itch.io

读 itch.io 官方博客的 RSS [`itch.io/blog.rss`](https://itch.io/blog.rss)，里面只有 itch.io 自己的帖子，
全站促销（Summer / Halloween / Winter / Black Friday 等）都在这里公告，一般在开始当天或提前几天发。没有提前公布的日程。

1. 读 RSS，取最近 45 天发的帖子（不按标题筛，交给 AI 判断是不是促销）；
2. 下载每篇帖子页，只取正文 `section.post_body`（不含评论）；
3. 每篇开头加上标题和发布日期，交给 DeepSeek，**只收 itch.io 官方办的全站促销**，Creator Day、合集包、个人开发者的促销都不收；
4. 同一场促销被两篇帖子提到时（预告、开始、延长），以新帖子为准。

时刻：帖子写了太平洋时间（如 `10:00 AM PT`）就照抄；没写就用 10:00 PT。文章说「现在已开始」但没写开始日期时，用发布日期。
`kind` 都是 `sale`。

### GOG（agent）

GOG 没有提前公布的日程，官方新闻只在促销开始时发，也没有可用的新闻列表（`gog.com/news` 会跳到首页），
所以交给通用的 agent（`agent.py`）。`gog.py` 里只有一份配置：要找什么、只认哪些域名（`gog.com`）、网页没写时刻时用什么（8:00 UTC）。

一次运行：

1. DeepSeek 用 tool calling 自己决定搜什么（DeepSeek Search）、打开哪些网页（DeepSeek Fetch），最多 8 轮、6 个网页；
   最后一轮只给它 `submit_events` 一个工具，逼它交结果；
2. 每条活动要带：名字、日期、可选的时刻和时区（照抄网页上的 `CET` / `UTC` / `PT` 等，代码换算）、来源网址、一句原文引文；
3. 代码逐条核对：来源是白名单域名、**这次真的打开过**、引文原样出现在那一页、结束日期在引文里；再过一遍通用校验。
   **不通过的只丢这一条**，其他照常写入，丢掉的原因存进 `rejected/`；
4. **按条更新（upsert）**：这次没搜到不代表活动没了，所以旧数据里还没结束的保留。
   **同一商店、结束日期（UTC）相同就算同一场**，用新的覆盖旧的：AI 每次给的名字可能不同（id 跟着变），而结束日期核对过，最稳定。

以后别的网站也没有固定来源时，写一份 `AgentSource` 配置就能复用，不用改 agent 本身。
`kind` 都是 `sale`。

## 接口

### `GET /v1/sale-events`

合并所有商店的文件，去掉已结束的，按开始时间排序：

```json
{
  "refreshedAt": "2026-11-01T10:36:27Z",
  "events": [
    {
      "id": "epic-2026-12-10-holiday-sale",
      "store": "epic",
      "kind": "sale",
      "name": "Holiday Sale",
      "start": "2026-12-10T16:00:00Z",
      "end": "2027-01-07T16:00:00Z",
      "sourceURL": "https://forums.unrealengine.com/t/2026-q4-promotional-guide-egs-promotions/2746185"
    }
  ]
}
```

- `refreshedAt` 取各商店里最早的那次成功刷新，表示最旧的那部分数据有多旧。
- 时刻都是 UTC、整秒（不带小数秒，所有时刻一个格式），`end` 是结束的那一刻（不含）。
- 成功响应带 `Cache-Control: public, max-age=3600`（数据每周才刷新一次）。
- 还没有任何数据或读不到存储时返回 503，数据损坏返回 500，错误体是 RFC 9457 `application/problem+json`。

### `GET /v1/app/version`

原样返回发版 workflow 写进 S3 的 `app-releases/latest.json`（见「发版」）：

```json
{
  "versionName": "1.0.0",
  "notes": "### Added\n\n- …\n\n### 新增\n\n- …",
  "downloadUrl": "https://d3sc3e54fl401h.cloudfront.net/app-releases/steaL-1.0.0.apk",
  "releaseUrl": "https://github.com/JohnWes7/steaL/releases/tag/v1.0.0"
}
```

- 四个字段都必填、都是字符串，和 App 的 DTO 对应。以后只能加字段，不能删或改名（老版本 App 一直在请求）；多出来的字段照样返回。
- `notes` 是 `CHANGELOG.md` 里这个版本的那一段（和 GitHub Release 描述里 CHANGELOG 的部分一样），App 按界面语言只显示英文或中文那几块。
- `downloadUrl` 指向**带版本号**的 APK，不用 `steaL-latest.apk`：固定名字的文件可能被 CDN 缓存成旧包，弹窗说新版本、下到的却是旧的，装上又弹。
- 成功响应带 `Cache-Control: public, max-age=300`：发版后在 App 里手动检查，最多 5 分钟能看到新版本。
- 还没发过正式版（没有 `latest.json`）返回 404；读不到存储返回 503；文件不是上面的格式返回 500（重跑发版 job 会重写）。
  错误体同样是 RFC 9457 `application/problem+json`；App 把任何非 2xx 都当作这次检查失败。

### 两个接口共用

- 线上还有网关生成的错误（响应体是 `{"message": "..."}`，不是 problem+json）：超过限流（每秒 10 次、突发 20，整个 stage 共用）返回 429；
  Lambda 并发打满返回 503；其他路径返回 404。429 和 503 都应稍后重试。
- 完整契约见仓库根的 [`api/openapi.yaml`](../api/openapi.yaml)（OpenAPI 3.1）：改了接口要一起改它。
  目前只写了 `GET /v1/sale-events`；`GET /v1/app/version` 等格式稳定后再加。

## 部署（AWS）

部署在 AWS 香港（`ap-east-1`），资源全部由 `infra/` 的 Terraform 管理：

- **读**：API Gateway HTTP API 两条路由，每条一个 Lambda（都是 python3.12、arm64、128 MB）：
  `GET /v1/sale-events` → `steal-sale-events-api` 只读活动数据；`GET /v1/app/version` → `steal-app-version-api` 只读 `latest.json`。
- **写**：EventBridge Scheduler 每个商店一个定时器，事件 `{"store": "..."}` → `steal-sale-events-refresh` Lambda（512 MB、超时 10 分钟）写 S3。
  执行失败不自动重试（每次都要调 DeepSeek，下一次定时会再跑）。
- **存储**：私有 bucket `steal-sale-events-{账号 ID}`，布局同本地 `.data/`（`sale-events/{store}.json` 与 `sale-events/rejected/`）；
  开了版本控制，覆盖前的旧版本留 180 天。
  发版用另一个私有 bucket `steal-app-releases-{账号 ID}`：`app-releases/` 下放 `latest.json` 和各版本的 APK；不开版本控制（写坏了重跑发版 job）。
- **APK 下载**：CloudFront distribution 经 OAC（Origin Access Control）读私有的发版 bucket，bucket policy 只让它读 `app-releases/*.apk`，
  `latest.json` 只能经接口拿。用 CloudFront 包月 **Free** 套餐（$0：每月 100 GB、100 万次请求，超出只会变慢、不收费），
  套餐要求挂一个 WAF web ACL，里面只有一条限速规则（同一个 IP 5 分钟超过 100 次就拦一阵）；CLOUDFRONT 范围的 web ACL 建在 `us-east-1`。
- **发版**：GitHub Actions 经 OIDC 扮演 `steal-release-publisher` 角色上传，GitHub 里不存 AWS key（见「发版」）。
- **权限**：每件事一个 IAM 角色：两个 api 各只读自己的数据、refresh 读写 `sale-events/`、scheduler 只能调 refresh、发版角色只能往 `app-releases/` 写。
- **失败通知**：还没有（SNS 邮件暂不做），失败只记在 CloudWatch Logs（各函数的日志都留 30 天）。

```sh
aws login --profile steal                     # 会话最长 12 小时
cd infra
cp terraform.tfvars.example terraform.tfvars  # 填云上专用的 DeepSeek key（不提交）
terraform init
terraform plan                                # 先看会建什么
terraform apply                               # 源码变了会先跑 scripts/build_refresh_lambda.py 重新打包
```

Terraform state 放在 S3 bucket `steal-tfstate-{账号 ID}`（`infra/s3_terraform_state.tf` 建的，`backend.tf` 的 `backend "s3"` 用它）：
私有、SSE-S3 加密、开版本控制（旧版本留 90 天）、`prevent_destroy`，**因为 state 里有 DeepSeek key 明文**。
`use_lockfile = true` 在 S3 里放一个 `.tflock` 锁文件，两台机器不会同时 apply（不用 DynamoDB，官方已弃用 DynamoDB 锁）。
macOS 和 Windows 都能跑 `terraform apply`：打包脚本是 Python、路径是相对路径、zip 固定文件权限，`backend/` 用 LF（根目录 `.gitattributes`），
所以两台机器打出来的包一样，换机器不会重新上传 Lambda。
`.terraform.lock.hcl` 要提交（锁住 provider 的精确版本，已含 darwin_arm64 和 windows_amd64 的 hash）。

已部署的地址（`terraform output` 能看到全部）：

- `GET /v1/sale-events`（2026-11-04）：`https://1gfwpsgqnc.execute-api.ap-east-1.amazonaws.com/v1/sale-events`
- `GET /v1/app/version`（2026-12-06）：`https://1gfwpsgqnc.execute-api.ap-east-1.amazonaws.com/v1/app/version`
- APK 下载（2026-12-06）：`https://d3sc3e54fl401h.cloudfront.net/app-releases/steaL-x.y.z.apk`

手动刷新一个商店（`store` 可选 `steam` / `epic` / `itchio` / `gog`）：

```sh
# 同步调用：等函数跑完，返回值写进 out.json（GOG 要半分钟左右）
aws lambda invoke --profile steal --region ap-east-1 --function-name steal-sale-events-refresh \
  --cli-binary-format raw-in-base64-out --payload '{"store":"steam"}' --cli-read-timeout 700 out.json
cat out.json

# 看日志（实时跟踪；不加 --follow 就看最近的）
aws logs tail /aws/lambda/steal-sale-events-refresh --profile steal --region ap-east-1 --since 30m --follow

# 看接口合并后的结果
curl -s https://1gfwpsgqnc.execute-api.ap-east-1.amazonaws.com/v1/sale-events
```

加 `--invocation-type Event` 就是异步调用，和定时器的调用方式一样：命令马上返回 202，结果只能看日志。

定时器（2026-11-06 起打开，`schedules_enabled = true`；`variables.tf` 的默认值是 `false`，新环境先手动调用确认能写进 S3 再打开）：
四家都是每周一次（2026-11-12 起；之前 itch.io / GOG 每天），Steam 周一 00:00、Epic 周一 00:10、itch.io 周一 01:00、GOG 周一 01:10（UTC），时间写在 `infra/scheduler_sale_events_refresh.tf`。
EventBridge Scheduler 没有「立即运行」，手动测试就用上面的 `aws lambda invoke`。要停掉就把 `terraform.tfvars` 里的 `schedules_enabled` 改成 `false` 再 `terraform apply`。

为了不绑定某一家云：`sale_events` 包、`api_core.py` 和 `version_core.py` 不依赖任何云 SDK，AWS 专用的只有 `functions/` 下的四个文件（`api_handler.py`、`version_handler.py`、`refresh_handler.py`、`s3_store.py`）。换云时只换它们和 Terraform。

## 发版（Android APK）

推 `v*` tag 时，仓库根的 [`.github/workflows/release.yml`](../.github/workflows/release.yml) 检查 tag、截出 `CHANGELOG.md` 里这个版本的那一段、
编译 release APK，签名证书或 `versionName` 不对就失败。然后按顺序：

1. 用 GitHub 的 OIDC token 换 `steal-release-publisher` 角色的临时凭证。角色只信任本仓库推的 `v*` tag，只能往 `app-releases/` 写（不能读、删、列）。
2. 上传 `app-releases/steaL-x.y.z.apk`；正式版还覆盖 `steaL-latest.apk`，带 `Cache-Control: public, max-age=300`，CloudFront 最多 5 分钟换成新包。
3. 发布 GitHub Release：APK、CHANGELOG 那一段，再加「Download / 下载」：这个版本的国内下载链接和 APK 的 SHA-256。
4. 正式版**最后**写 `app-releases/latest.json`，所以它不会指向还没上传的 APK 或还没建好的 Release 页。

带 `-` 的 tag（如 `v0.1.1-test`）是 pre-release：只传自己的 APK，不碰 `steaL-latest.apk` 和 `latest.json`，不会给任何人弹更新，
可以拿来测上传和 Release 页。

workflow 从三个 GitHub 仓库变量读 AWS 的值（Settings → Secrets and variables → Actions → **Variables**：都不敏感，所以不是 secret），
值从 `terraform output` 抄；缺了任何一个，workflow 在编译前就失败：

| 仓库变量 | 对应的 `terraform output` | 用途 |
|---|---|---|
| `AWS_RELEASE_ROLE_ARN` | `release_role_arn` | 要扮演的角色 |
| `AWS_RELEASES_BUCKET` | `releases_bucket_name` | 上传到哪个 bucket |
| `APP_DOWNLOAD_BASE_URL` | `app_download_base_url` | 拼 `downloadUrl` 和 Release 页上的国内下载链接 |

以后换 CloudFront 域名或 bucket，只改这三个变量，不用改 workflow。

给 README 用的固定下载链接是 `https://d3sc3e54fl401h.cloudfront.net/app-releases/steaL-latest.apk`，第一次正式版之后才有（之前返回 403）。

## 已知限制

- **Epic 指南的标题换了格式就认不出来**（比如改成 `Q1 2027 Promotional Guide`）：新帖子会被过滤掉，代码继续用旧的两篇。
  旧指南里还有没结束的活动时，校验照常通过，新季度的活动就悄悄缺了；等旧活动全部结束才会报「no upcoming events left」。
  不会写坏数据，但会有一段时间缺数据。可以补的检查：选中的指南里必须有当前或下一季度的那篇，否则直接报错。
- **刷新失败还没有通知**：失败只记在 CloudWatch Logs、AI 输出存进 S3 的 `rejected/`，要主动去看；以后可以接 SNS 邮件。
- **itch.io / GOG 最多晚 7 天才收录**：它们只在促销开始时发公告，而定时器每周才跑一次。
- **Lambda 并发配额只有 10**（新账号默认，可申请提高）：请求一多 Lambda 先被限，网关返回 503。
- **Epic 只能看到 1 到 1.5 个月后**，Steam 大约能看到半年后。
- **校验只核对名字，不核对日期**：名字必须原样出现在正文里，防止 AI 编造活动；日期抄错但看起来合理（结束晚于开始、不超过 31 天）时拦不住。
  Epic 指南写了天数（`| 14 Days`），以后可以拿来核对。
- **Epic 的时刻是推断的**，见上面「时刻」。
- **GOG 的开始时间不准**：新闻常只写「已开始」和结束时刻，开始日期用搜索结果的日期，可能差一天，时刻用默认 8:00 UTC。
- **GOG 同一场活动的名字每次运行可能不同**（实测一次抄成文章标题、一次抄成「Anniversary Sale」），所以按结束日期去重；
  代价是同一商店两场全站促销恰好同一天结束时会被合并成一条（少见）。
- **GOG 每次结果不完全一样**，也比固定来源贵：每次约十几次搜索 / 打开网页加多轮对话。
- **itch.io 只能看到正在进行或几天后开始的促销**；帖子没写时刻时用 10:00 PT，往年也出现过 11am PT，可能差一小时。
  开始日期缺失时用发布日期，促销实际可能早一两天开始。
