"""在本机起和线上一样的两个接口，读 `.data/` 里的文件，不碰云：
Serves the same two endpoints as production locally, from the files in `.data/`, without touching the cloud:

- `GET /v1/sale-events`：refresh 写进 `.data/sale-events/` 的文件 / the files refresh wrote into `.data/sale-events/`.
- `GET /v1/app/version`：手动放进去的 `.data/app-releases/latest.json`（线上由发版 workflow 写）
  / a hand-placed `.data/app-releases/latest.json` (written by the release workflow in production).

用法 / Usage（在 `backend/` 里 / from `backend/`）:

    uv run python scripts/refresh_local.py   # 先刷新一次，写出 .data/sale-events/steam.json
    uv run python scripts/serve_local.py     # http://127.0.0.1:8000/v1/sale-events、/v1/app/version

只用标准库的 `http.server`，只在本地用，不会被打包上云。
Uses the standard library `http.server`; local only and never deployed.
"""

import argparse
import logging
import sys
from datetime import UTC, datetime
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit

BACKEND_ROOT = Path(__file__).resolve().parents[1]
SALE_EVENTS_DIR = BACKEND_ROOT / "functions" / "sale_events_api"
APP_VERSION_DIR = BACKEND_ROOT / "functions" / "app_version_api"

# api_core.py 和 version_core.py 是各自 Lambda 单独部署的文件，不在 sale_events 包里，所以把它们的目录加进 import 路径。
# api_core.py and version_core.py are deployed with their own Lambdas outside the sale_events package, so their folders
# are added to the import path.
sys.path.insert(0, str(SALE_EVENTS_DIR))
sys.path.insert(0, str(APP_VERSION_DIR))
import api_core  # noqa: E402
import version_core  # noqa: E402

SALE_EVENTS_PATH = "/v1/sale-events"
APP_VERSION_PATH = "/v1/app/version"


def make_file_reader(data_root: Path):
    """返回一个读 `{data_root}/sale-events/*.json` 的函数（不含 `rejected/`）。
    Returns a function that reads `{data_root}/sale-events/*.json` (excluding `rejected/`).

    - Parameter data_root: 本地数据目录 / The local data directory.
    - Returns: 每次调用都重新读文件的函数 / A function that rereads the files on every call.
    """
    events_dir = data_root / "sale-events"

    def read_store_files() -> list[str]:
        if not events_dir.exists():
            return []
        paths = sorted(events_dir.glob("*.json"))
        return [path.read_text(encoding="utf-8") for path in paths]

    return read_store_files


def make_latest_file_reader(data_root: Path):
    """返回一个读 `{data_root}/app-releases/latest.json` 的函数，文件不存在时返回 `None`（同 S3 的 `NoSuchKey`）。
    Returns a function that reads `{data_root}/app-releases/latest.json`, or `None` when the file is missing (like
    S3's `NoSuchKey`).

    - Parameter data_root: 本地数据目录 / The local data directory.
    - Returns: 每次调用都重新读文件的函数 / A function that rereads the file on every call.
    """
    latest_path = data_root / "app-releases" / "latest.json"

    def read_latest_file() -> str | None:
        if not latest_path.exists():
            return None
        return latest_path.read_text(encoding="utf-8")

    return read_latest_file


def make_handler(read_store_files, read_latest_file):
    """生成处理请求的类：按路径交给 `api_core.list_sale_events` 或 `version_core.get_app_version`，同线上 API Gateway 的路由。
    Builds the request handler class: routes by path to `api_core.list_sale_events` or `version_core.get_app_version`,
    like the API Gateway routes in production.
    """

    class LocalApiHandler(BaseHTTPRequestHandler):
        def do_GET(self) -> None:
            # 只看路径，忽略查询参数。
            # Match the path only and ignore any query string.
            request_path = urlsplit(self.path).path
            if request_path == SALE_EVENTS_PATH:
                now = datetime.now(UTC)
                response = api_core.list_sale_events(read_store_files, now)
            elif request_path == APP_VERSION_PATH:
                response = version_core.get_app_version(read_latest_file)
            else:
                detail = f"Only {SALE_EVENTS_PATH} and {APP_VERSION_PATH} exist."
                response = api_core.problem_response(404, "Not Found", detail)
            self.send_api_response(response)

        def send_api_response(self, response: api_core.Response | version_core.Response) -> None:
            body = response.body.encode("utf-8")
            self.send_response(response.status)
            for name, value in response.headers.items():
                self.send_header(name, value)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

    return LocalApiHandler


def main() -> int:
    """命令行入口，返回进程退出码。
    The command-line entry point; returns the process exit code.
    """
    parser = argparse.ArgumentParser(description="Serve the backend API locally.")
    parser.add_argument("--data", type=Path, default=BACKEND_ROOT / ".data", help="local data directory")
    parser.add_argument("--host", default="127.0.0.1", help="address to listen on")
    parser.add_argument("--port", type=int, default=8000, help="port to listen on")
    arguments = parser.parse_args()

    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(name)s: %(message)s")

    read_store_files = make_file_reader(arguments.data)
    read_latest_file = make_latest_file_reader(arguments.data)
    handler_class = make_handler(read_store_files, read_latest_file)
    server = ThreadingHTTPServer((arguments.host, arguments.port), handler_class)
    base_url = f"http://{arguments.host}:{arguments.port}"
    print(f"Serving {base_url}{SALE_EVENTS_PATH} and {base_url}{APP_VERSION_PATH} from {arguments.data}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
