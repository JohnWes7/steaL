# steaL backend: architecture

[中文](README.zh-CN.md)

This document explains the backend architecture shown in [architecture.png](architecture.png) (editable source:
[architecture.drawio](architecture.drawio)). The circled numbers ① to ⑫ below match the numbered arrows in the diagram.

![Backend architecture](architecture.png)

> **Status.** The diagram shows the target architecture. The sale event calendar (①, ④–⑦) and the GitHub
> Release workflow (⑨, ⑩) are live. The app version endpoint and the APK mirror (②, ⑧, ⑪, ⑫) are partly deployed:
> the `steal-app-version-api` Lambda, the release bucket, CloudFront (with WAF and the Free plan) and the GitHub OIDC
> role exist, while the release workflow's uploads are being built.
> [`../README.md`](../README.md) lists what is deployed.

## 1. Overview

Everything on AWS runs in Hong Kong (`ap-east-1`), close to users in mainland China, and is managed by Terraform in
[`../infra/`](../infra/). The apps also call a few third-party APIs directly (ITAD, Steam, Firebase on iOS); those
are not part of this backend and are left out of the diagram, except the GitHub API used by the update check.

| Where | Service | Role |
|---|---|---|
| AWS | API Gateway (HTTP API) | Public read API, throttled to 10 requests/s (burst 20) for the whole stage |
| AWS | Lambda `steal-sale-events-api` | `GET /v1/sale-events`: merges the store files into one list |
| AWS | Lambda `steal-app-version-api` | `GET /v1/app/version`: returns `latest.json`, the update check's fallback |
| AWS | Lambda `steal-sale-events-refresh` | Refreshes one store per run: fetch, extract with DeepSeek, validate, save |
| AWS | EventBridge Scheduler | One weekly schedule per store |
| AWS | S3 `steal-sale-events-<account>` | `sale-events/{store}.json` and rejected AI output |
| AWS | S3 `steal-app-releases-<account>` | `latest.json` and the APKs for the mirror |
| AWS | CloudFront + WAF | Public APK downloads from the private release bucket, on the flat-rate Free plan |
| AWS | IAM | One role per Lambda, the scheduler's role, and the GitHub OIDC release role |
| AWS | CloudWatch Logs | Each Lambda's logs, kept 30 days |
| AWS | S3 `steal-tfstate-<account>` | Terraform state (encrypted, versioned) |
| GitHub | Actions `release.yml` | On a `v*` tag: build, sign and check the APK, publish it |
| GitHub | Releases / REST API | Release pages with the APK; `releases/latest` is the update check's first source |
| Third party | Store pages, DeepSeek API | Sources of the sale dates, and the model that copies them |

## 2. Read API (① ②)

Both endpoints sit behind one HTTP API, and **each endpoint has its own Lambda**:

- `steal-sale-events-api` (①) reads every `sale-events/*.json`, drops ended events, sorts by start, and returns them
  with `Cache-Control: public, max-age=3600` (the data refreshes weekly).
- `steal-app-version-api` (②) returns `app-releases/latest.json` as is, with `Cache-Control: public, max-age=300`, so a
  manual check in the app sees a new release within five minutes. Before the first full release there is no
  `latest.json` and it returns 404.

One Lambda per endpoint keeps each one to a single job and lets each role read only its own data (AWS recommends
single-purpose functions over one function serving many routes). Both Lambdas use only the standard library and the
runtime's boto3, and their core logic is cloud-neutral: only the thin `*_handler.py` entry points know about AWS.

Errors are RFC 9457 `application/problem+json` (503 when storage is unreadable, 500 when the data is corrupted). The
gateway itself returns 429 when throttled and 503 when Lambda concurrency is exhausted; clients retry both later.

## 3. Update check and APK download (② ③ ⑧)

The Android app checks for updates once per cold start and from Settings:

1. It asks the GitHub REST API for `releases/latest` first (③, 5 s timeout). That endpoint only returns full releases.
2. Only if GitHub fails or returns 404 does it ask `GET /v1/app/version` (②). This matters in mainland China, where
   GitHub is often slow or unreachable.
3. Either answer carries a download link. The app opens it in the browser, and the download goes straight to
   CloudFront (⑧): **API Gateway and Lambda are not involved in downloads.**

`latest.json` has four required string fields, the same as the app's DTO; fields may be added later but never removed
or renamed, because old app versions keep requesting it:

```json
{
  "versionName": "1.0.0",
  "notes": "### Added\n\n- …\n\n### 新增\n\n- …",
  "downloadUrl": "https://<distribution>.cloudfront.net/app-releases/steaL-1.0.0.apk",
  "releaseUrl": "https://github.com/JohnWes7/steaL/releases/tag/v1.0.0"
}
```

Files in the release bucket:

| Key | Written | Used by |
|---|---|---|
| `app-releases/steaL-x.y.z.apk` | Once per version, never overwritten | `downloadUrl` in `latest.json`, and the "download in China" link on that version's Release page |
| `app-releases/steaL-latest.apk` | Overwritten by every full release | Only the README's download link, which never has to change |
| `app-releases/latest.json` | Overwritten by every full release | `steal-app-version-api` only (not public) |

The update dialog links to a **versioned** file on purpose: a fixed name could be served stale from the CDN cache, so
the dialog would offer 1.2.0 but download 1.1.0, and the next launch would offer the update again. A stale
`steaL-latest.apk` from the README is harmless, because the installed app then updates itself.

CloudFront reads the private bucket through Origin Access Control and only `*.apk` is readable; the bucket keeps Block
Public Access on. The distribution is on CloudFront's flat-rate **Free** plan: 100 GB and 1 million requests a month,
and going over it never costs money (the service may slow down instead). The plan includes the attached WAF web ACL.

## 4. Sale event refresh (④–⑦)

④ Each store has a weekly EventBridge Scheduler schedule that invokes the refresh Lambda with `{"store": "..."}`.
⑤ The Lambda fetches that store's official source (Steamworks events page, Epic's quarterly guide on its developer
forum, itch.io's blog RSS; for GOG an agent searches and opens pages itself). ⑥ DeepSeek only copies names and dates;
time zones, IDs and validation are code. ⑦ A validated result replaces the store's file (GOG is upserted per event);
a rejected one is saved under `sale-events/rejected/` and the old data stays. Failed runs are not retried
automatically: the next schedule runs again. Details per source are in [`../README.md`](../README.md).

## 5. Release pipeline (⑨–⑫)

⑨ Pushing a `v*` tag starts [`.github/workflows/release.yml`](../../.github/workflows/release.yml). It checks the tag
format, reads that version's section of `CHANGELOG.md`, builds the release APK, and fails unless the signing
certificate and `versionName` are the expected ones. Then, in this order:

1. ⑪ It trades its GitHub OIDC token for temporary credentials of the release role. No long-lived AWS keys are stored
   in GitHub.
2. ⑫ It uploads `steaL-x.y.z.apk`; a full release also overwrites `steaL-latest.apk`.
3. ⑩ It publishes the GitHub Release: the APK, the CHANGELOG section, the China download link for this version and the
   APK's SHA-256.
4. ⑫ A full release writes `latest.json` **last**, so it never points at a file or page that does not exist yet.

Tags with a `-` (such as `v0.1.1-test`) are pre-releases: they upload only their own APK and never touch
`steaL-latest.apk` or `latest.json`, so the whole path can be tested without offering an update to anyone.

## 6. Security

- **All buckets are private** with Block Public Access on and SSE-S3 encryption. Public reads go through CloudFront
  only, and only for `*.apk`.
- **One IAM role per job**, each with the least access it needs:

  | Role | Can do |
  |---|---|
  | `steal-sale-events-api` | List and read `sale-events/` |
  | `steal-app-version-api` | Read `app-releases/latest.json` |
  | `steal-sale-events-refresh` | Read and write `sale-events/` |
  | Scheduler | Invoke the refresh Lambda only |
  | GitHub release role | `PutObject` on `app-releases/*` only; trusted only for this repository's `v*` tags through GitHub OIDC |

- **Secrets.** The DeepSeek key is a refresh Lambda environment variable (encrypted at rest), passed to Terraform from
  an uncommitted `terraform.tfvars`. Terraform state contains it, so the state bucket is encrypted, versioned and
  private. Signing keys live only in GitHub Actions secrets; the workflow checks the certificate's SHA-256 before
  publishing.
- **Abuse.** API Gateway throttling caps request rates, and the CloudFront flat-rate plan with WAF caps the cost of
  download floods at $0.

## 7. Cost

The expected monthly bill is zero: Lambda, API Gateway, S3 and Scheduler stay inside the free tier at this traffic,
and CloudFront is on the flat-rate Free plan. The variable cost is DeepSeek (prepaid credit) for refreshes. A $1
monthly AWS Budget alert covers the account. If the flat-rate plan ever becomes unavailable, the distribution
can fall back to pay-as-you-go CloudFront (1 TB a month free) without changing any download URL; the WAF web ACL
must then be removed, because outside the plan it costs at least $5 a month.

## 8. Key design decisions

| Decision | Why |
|---|---|
| AWS Hong Kong | Closest region to mainland China that needs no ICP filing |
| One Lambda per endpoint | Single responsibility, least-privilege roles, independent deploys |
| JSON files in S3, no database | One writer per file, whole-object replacement, versioning for rollback; reads are cheap |
| Cloud-neutral core, thin AWS handlers | Business logic runs locally and could move clouds by replacing the handlers and Terraform |
| GitHub first, own backend as fallback | GitHub needs no infrastructure; the backend covers networks where GitHub is unreachable |
| Versioned APK names for updates | Avoids stale CDN copies that would cause an endless update loop |
| `latest.json` written last | It never points at an APK or a Release page that is not there yet |
| GitHub OIDC instead of access keys | Nothing long-lived to leak; the role only trusts this repository's tags |
| CloudFront flat-rate Free plan | Cost cannot grow even if downloads are abused |

## 9. Diagram maintenance

- `architecture.drawio` is the single source of truth; always edit it, never the PNG. The README in each language
  refers to the same diagram, whose text is in English only.
- Open it in [draw.io desktop](https://github.com/jgraph/drawio-desktop), [app.diagrams.net](https://app.diagrams.net)
  or the VS Code "Draw.io Integration" extension. Icons come from draw.io's AWS 4 library.
- After editing, export a new `architecture.png` from `backend/architecture/`:

  ```sh
  draw.io --export --format png --scale 1 --border 10 --output architecture.png architecture.drawio
  ```

  On Windows the executable is `%LOCALAPPDATA%\Programs\draw.io\draw.io.exe` for a per-user install.
- Keep the numbered flows in the diagram's legend and in this document (both languages) in step.
