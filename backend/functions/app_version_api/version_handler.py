"""AWS 专用：app_version_api Lambda 的入口。从 S3 读 `app-releases/latest.json`，交给与云无关的
`version_core.get_app_version`，转成 HTTP API 的响应。
AWS only: the app_version_api Lambda's entry point. Reads `app-releases/latest.json` from S3, hands it to the
cloud-neutral `version_core.get_app_version`, and converts the result to an HTTP API response.

API Gateway HTTP API 只把 `GET /v1/app/version` 路由到这里。
API Gateway HTTP API only routes `GET /v1/app/version` here.
"""

import functools
import os
from collections.abc import Callable
from typing import Any

import boto3
import version_core
from botocore.exceptions import BotoCoreError, ClientError

LATEST_KEY = "app-releases/latest.json"


@functools.cache
def get_s3_client() -> Any:
    """返回复用的 S3 客户端。
    Returns the reused S3 client.

    放在 handler 外面缓存，热启动的调用之间复用连接（AWS 的 Lambda 最佳实践）；测试时替换掉这个函数。
    Cached outside the handler so warm invocations reuse the connection (an AWS Lambda best practice); tests replace it.
    """
    return boto3.client("s3")


def make_reader(client: Any, bucket: str) -> Callable[[], str | None]:
    """返回一个读取 `app-releases/latest.json` 的函数。
    Returns a function that reads `app-releases/latest.json`.

    文件不存在返回 `None`（`version_core` 转成 404）；其他读不到的情况抛 `OSError`（转成 503）。
    A missing file returns `None` (`version_core` turns it into a 404); any other read failure raises `OSError`
    (turned into a 503).

    S3 只有在调用方有 `s3:ListBucket` 权限时才对不存在的对象报 `NoSuchKey`，否则报 `AccessDenied`；
    所以这个 Lambda 的角色要有 ListBucket，不然「还没发版」会变成 503。
    S3 only reports `NoSuchKey` for a missing object when the caller has `s3:ListBucket`, and `AccessDenied`
    otherwise; so this Lambda's role needs ListBucket, or "no release yet" becomes a 503.
    """

    def read_latest_file() -> str | None:
        try:
            response = client.get_object(Bucket=bucket, Key=LATEST_KEY)
            body = response["Body"].read()
        except ClientError as error:
            error_code = error.response.get("Error", {}).get("Code")
            if error_code == "NoSuchKey":
                return None
            raise OSError(f"reading s3://{bucket}/{LATEST_KEY} failed") from error
        except BotoCoreError as error:
            raise OSError(f"reading s3://{bucket}/{LATEST_KEY} failed") from error
        return body.decode("utf-8")

    return read_latest_file


def to_http_api_response(response: version_core.Response) -> dict[str, Any]:
    """把与云无关的 `Response` 转成 HTTP API（payload 2.0）要的格式。
    Converts the cloud-neutral `Response` into the HTTP API (payload 2.0) format.
    """
    return {
        "statusCode": response.status,
        "headers": response.headers,
        "body": response.body,
        "isBase64Encoded": False,
    }


def handler(event: dict[str, Any], context: Any) -> dict[str, Any]:
    """Lambda 入口：返回最新正式版的信息。
    Lambda entry point: returns the latest full release.
    """
    reader = make_reader(get_s3_client(), os.environ["RELEASES_BUCKET_NAME"])
    response = version_core.get_app_version(reader)
    return to_http_api_response(response)
