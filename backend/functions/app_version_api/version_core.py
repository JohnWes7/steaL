"""app_version_api 的核心逻辑（不是入口）：处理 `GET /v1/app/version`，原样返回发版 workflow 写的 `latest.json`。
The core logic of app_version_api (not the entry point): handles `GET /v1/app/version` by returning the
`latest.json` written by the release workflow as is.

这是 App 检查更新的后端兜底：App 先问 GitHub 的 latest release，GitHub 失败或 404 才问这里。
This is the backend fallback of the app's update check: the app asks GitHub's latest release first and only asks
here when GitHub fails or returns 404.

入口：AWS 是 `version_handler.py`，本地是 `scripts/serve_local.py`。
Entry points: `version_handler.py` on AWS, `scripts/serve_local.py` locally.

只用标准库，与云无关：怎么读 `latest.json` 由调用方传入（本地读 `.data/`，AWS 上读 S3），结果是普通的 `Response`，
由各家云的 handler 转成自己的格式。
Standard library only and cloud-neutral: how `latest.json` is read is passed in (`.data/` locally, S3 on AWS), and
the result is a plain `Response` that each cloud's handler converts to its own format.

`Response` 和 `problem_response` 与 `sale_events_api/api_core.py` 里的一样，是有意复制的：每个 Lambda 的目录自己就能打包。
`Response` and `problem_response` match the ones in `sale_events_api/api_core.py` on purpose: each Lambda's folder
can be packaged on its own.
"""

import json
import logging
from collections.abc import Callable
from dataclasses import dataclass, field

logger = logging.getLogger(__name__)

CACHE_CONTROL = "public, max-age=300"
"""成功响应的缓存头：App 共用的 HTTP 缓存照它存，发版后设置里手动检查最多晚 5 分钟看到新版本。
The cache header for successful responses: the app's shared HTTP cache follows it, so a manual check in Settings
sees a new release within 5 minutes.
"""

REQUIRED_FIELDS = ("versionName", "notes", "downloadUrl", "releaseUrl")
"""`latest.json` 必须有的字段，都是字符串；App 的 DTO 少一个就整个解码失败。
The fields `latest.json` must have, all strings; the app's DTO fails to decode the whole response if one is missing.
"""


@dataclass
class Response:
    """与云无关的 HTTP 响应。
    A cloud-neutral HTTP response.
    """

    status: int
    body: str
    headers: dict[str, str] = field(default_factory=dict)


def problem_response(status: int, title: str, detail: str) -> Response:
    """生成 RFC 9457 Problem Details 错误响应。
    Builds an RFC 9457 Problem Details error response.
    """
    payload = {"type": "about:blank", "title": title, "status": status, "detail": detail}
    body = json.dumps(payload)
    headers = {"Content-Type": "application/problem+json"}
    return Response(status=status, body=body, headers=headers)


def is_valid_app_version(text: str) -> bool:
    """`latest.json` 的内容是不是 App 能解码的样子：一个对象，`REQUIRED_FIELDS` 每个都是字符串。
    Whether `latest.json` has the shape the app can decode: an object whose `REQUIRED_FIELDS` are all strings.

    多出来的字段不算错：以后只加字段，老版本 App 会忽略它们。
    Extra fields are fine: fields are only ever added later, and older apps ignore them.
    """
    try:
        payload = json.loads(text)
    except ValueError:
        return False

    if not isinstance(payload, dict):
        return False

    for field_name in REQUIRED_FIELDS:
        value = payload.get(field_name)
        if not isinstance(value, str):
            return False
    return True


def get_app_version(read_latest_file: Callable[[], str | None]) -> Response:
    """处理 `GET /v1/app/version`：原样返回 `latest.json`。
    Handles `GET /v1/app/version`: returns `latest.json` as is.

    还没发过正式版（文件不存在）是 404；读不到存储是 503；内容不对是 500。App 把任何非 2xx 都当后端失败。
    No full release yet (the file is missing) is 404; unreadable storage is 503; bad content is 500. The app treats
    any non-2xx status as a backend failure.

    - Parameter read_latest_file: 返回 `latest.json` 的文本，文件不存在时返回 `None`，读不到存储时抛 `OSError`
      / Returns the text of `latest.json`, `None` when the file is missing, and raises `OSError` when storage is
      unreadable.
    - Returns: 要发给客户端的响应 / The response to send to the client.
    """
    try:
        latest_text = read_latest_file()
    except OSError as error:
        logger.error("Reading latest.json failed: %s", error)
        return problem_response(503, "Service Unavailable", "App release storage is unreadable.")

    if latest_text is None:
        return problem_response(404, "Not Found", "No app release has been published yet.")

    if not is_valid_app_version(latest_text):
        # workflow 写坏了：重跑发版 job 会重新写一份。
        # The workflow wrote a bad file; rerunning the release job writes it again.
        logger.error("latest.json is not a valid app version: %r", latest_text[:200])
        return problem_response(500, "Internal Server Error", "App release data is corrupted.")

    headers = {"Content-Type": "application/json", "Cache-Control": CACHE_CONTROL}
    return Response(status=200, body=latest_text, headers=headers)
